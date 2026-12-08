package main

import (
	"context"
	"crypto/rand"
	"embed"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"log"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"os/exec"
	"path"
	"path/filepath"
	"regexp"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"
)

//go:embed web
var web embed.FS

var sites = []string{"https://11254shop.top", "https://hxty4.com"}
var nextData = regexp.MustCompile(`(?is)<script\b[^>]*\bid=["']__NEXT_DATA__["'][^>]*>(.*?)</script>`)
var roomPath = regexp.MustCompile(`^/live/([0-9]{1,15})/?$`)
var attributeURI = regexp.MustCompile(`URI="([^"]+)"`)
var publicRangesExcluded = []netip.Prefix{
	netip.MustParsePrefix("100.64.0.0/10"),
	netip.MustParsePrefix("192.0.0.0/24"),
	netip.MustParsePrefix("198.18.0.0/15"),
	netip.MustParsePrefix("2001:db8::/32"),
	netip.MustParsePrefix("64:ff9b::/96"),
	netip.MustParsePrefix("2002::/16"),
}

type room struct {
	URL    string `json:"url"`
	Title  string `json:"title"`
	Anchor string `json:"anchor"`
	Sport  string `json:"sport"`
}

type sourcePage struct {
	Props struct {
		Page struct {
			Directory struct {
				Page    int `json:"current"`
				Pages   int `json:"pages"`
				Records []struct {
					ID     json.Number `json:"roomId"`
					Title  string      `json:"title"`
					Anchor string      `json:"nickname"`
					Sport  string      `json:"liveTypeName"`
					Status int         `json:"status"`
					Hidden int         `json:"isHide"`
				} `json:"records"`
			} `json:"liveAnchorList"`
			Detail struct {
				Status  int               `json:"status"`
				Title   string            `json:"liveTitle"`
				Anchor  string            `json:"nickname"`
				Address map[string]string `json:"playAddr"`
			} `json:"liveDetailProp"`
			CanPlay bool `json:"canPlay"`
			Replay  bool `json:"playBack"`
		} `json:"pageProps"`
	} `json:"props"`
}

type bookmark struct {
	URL  string `json:"url"`
	Name string `json:"name"`
}

type app struct {
	client        *http.Client
	token         string
	favoritesPath string
	favoritesMu   sync.Mutex
	quit          func()
}

func main() {
	if err := start(); err != nil {
		log.Fatal(err)
	}
}

func start() error {
	listener, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		return err
	}
	defer listener.Close()
	var random [24]byte
	if _, err = rand.Read(random[:]); err != nil {
		return err
	}
	config, err := os.UserConfigDir()
	if err != nil {
		return err
	}
	a := &app{
		client:        publicHTTP(),
		token:         "/" + hex.EncodeToString(random[:]),
		favoritesPath: filepath.Join(config, "YingqiTV", "favorites.json"),
	}
	server := &http.Server{ReadHeaderTimeout: 5 * time.Second}
	stopped := make(chan struct{})
	var shutdown sync.Once
	a.quit = func() {
		shutdown.Do(func() {
			ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
			defer cancel()
			_ = server.Shutdown(ctx)
			close(stopped)
		})
	}
	server.Handler = a.routes(listener.Addr().String())
	address := "http://" + listener.Addr().String() + a.token + "/"
	fmt.Println(address)
	if len(os.Args) < 2 || os.Args[1] != "--no-open" {
		if err := openBrowser(address); err != nil {
			return err
		}
	}
	err = server.Serve(listener)
	if errors.Is(err, http.ErrServerClosed) {
		<-stopped
		return nil
	}
	return err
}

func openBrowser(address string) error {
	switch runtime.GOOS {
	case "windows":
		return exec.Command("rundll32.exe", "url.dll,FileProtocolHandler", address).Start()
	case "darwin":
		return exec.Command("open", address).Start()
	default:
		return exec.Command("xdg-open", address).Start()
	}
}

func (a *app) routes(host string) http.Handler {
	mux := http.NewServeMux()
	assets, _ := fs.Sub(web, "web")
	mux.HandleFunc("GET /api/rooms", a.rooms)
	mux.HandleFunc("GET /api/resolve", a.resolve)
	mux.HandleFunc("GET /api/media", a.media)
	mux.HandleFunc("GET /api/favorites", a.readFavorites)
	mux.HandleFunc("PUT /api/favorites", a.writeFavorites)
	mux.HandleFunc("POST /api/quit", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusNoContent)
		go a.quit()
	})
	mux.Handle("/", http.FileServer(http.FS(assets)))
	handler := http.StripPrefix(a.token, mux)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Host != host || !strings.HasPrefix(r.URL.Path, a.token+"/") {
			http.NotFound(w, r)
			return
		}
		if r.Method != http.MethodGet && r.Method != http.MethodHead && r.Header.Get("Origin") != "http://"+host {
			http.Error(w, "无法验证本机页面来源", http.StatusForbidden)
			return
		}
		w.Header().Set("Cache-Control", "no-store")
		w.Header().Set("Referrer-Policy", "no-referrer")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Content-Security-Policy", "default-src 'self'; media-src 'self' blob:; worker-src 'self' blob:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'")
		handler.ServeHTTP(w, r)
	})
}

func publicURL(value string) (*url.URL, error) {
	u, err := url.Parse(value)
	if err != nil || u.Scheme != "https" || u.Hostname() == "" || u.User != nil ||
		(u.Port() != "" && u.Port() != "443") || strings.ContainsAny(value, " \n\r\t") {
		return nil, errors.New("请输入可访问的 HTTPS 链接")
	}
	u.Fragment = ""
	return u, nil
}

func isPublic(ip netip.Addr) bool {
	ip = ip.Unmap()
	if !ip.IsGlobalUnicast() || ip.IsPrivate() || ip.IsLoopback() || ip.IsLinkLocalUnicast() {
		return false
	}
	for _, prefix := range publicRangesExcluded {
		if prefix.Contains(ip) {
			return false
		}
	}
	return true
}

func publicHTTP() *http.Client {
	transport := http.DefaultTransport.(*http.Transport).Clone()
	transport.Proxy = nil
	dialer := &net.Dialer{Timeout: 5 * time.Second}
	transport.DialContext = func(ctx context.Context, network, address string) (net.Conn, error) {
		host, port, err := net.SplitHostPort(address)
		if err != nil {
			return nil, err
		}
		ips, err := net.DefaultResolver.LookupNetIP(ctx, "ip", host)
		if err != nil {
			return nil, err
		}
		for _, ip := range ips {
			if isPublic(ip) {
				conn, dialErr := dialer.DialContext(ctx, network, net.JoinHostPort(ip.String(), port))
				if dialErr == nil {
					return conn, nil
				}
			}
		}
		return nil, errors.New("来源地址不可访问")
	}
	return &http.Client{Transport: transport, Timeout: 25 * time.Second, CheckRedirect: func(r *http.Request, via []*http.Request) error {
		if len(via) >= 5 {
			return errors.New("来源重定向次数过多")
		}
		_, err := publicURL(r.URL.String())
		return err
	}}
}

func sourceHost(u *url.URL) bool {
	for _, site := range sites {
		if "https://"+u.Hostname() == site {
			return true
		}
	}
	return false
}

func (a *app) fetch(ctx context.Context, u *url.URL, ref string, rangeHeader string) (*http.Response, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, u.String(), nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36")
	if ref != "" {
		req.Header.Set("Referer", ref)
	}
	if rangeHeader != "" {
		req.Header.Set("Range", rangeHeader)
	}
	return a.client.Do(req)
}

func (a *app) page(ctx context.Context, address string) (sourcePage, error) {
	var page sourcePage
	u, err := publicURL(address)
	if err != nil {
		return page, err
	}
	response, err := a.fetch(ctx, u, "", "")
	if err != nil {
		return page, err
	}
	defer response.Body.Close()
	if response.StatusCode != 200 {
		return page, errors.New("房间网页暂不可用")
	}
	data, err := io.ReadAll(io.LimitReader(response.Body, 2<<20))
	if err != nil {
		return page, err
	}
	match := nextData.FindSubmatch(data)
	if len(match) != 2 {
		return page, errors.New("未读取到直播数据")
	}
	err = json.Unmarshal(match[1], &page)
	return page, err
}

func (a *app) listSite(ctx context.Context, site string) ([]room, error) {
	var result []room
	var lastErr error
	for i, pages := 1, 1; i <= pages && i <= 100; i++ {
		data, err := a.page(ctx, site+"/live?pageNum="+strconv.Itoa(i))
		if err != nil {
			lastErr = err
			break
		}
		list := data.Props.Page.Directory
		if list.Page != i {
			lastErr = errors.New("目录页码有变动")
			break
		}
		pages = list.Pages
		for _, item := range list.Records {
			id := strings.TrimLeft(item.ID.String(), "0")
			roomID := "/live/" + id
			if item.Hidden != 0 || item.Status != 1 || !roomPath.MatchString(roomID) ||
				(item.Sport != "足球" && item.Sport != "篮球") {
				continue
			}
			result = append(result, room{URL: site + roomID, Title: item.Title, Anchor: item.Anchor, Sport: item.Sport})
		}
	}
	return result, lastErr
}

func (a *app) rooms(w http.ResponseWriter, r *http.Request) {
	ctx, cancel := context.WithTimeout(r.Context(), 22*time.Second)
	defer cancel()
	type catalogResult struct {
		rooms []room
		err   error
	}
	channels := make([]chan catalogResult, len(sites))
	for i, site := range sites {
		out := make(chan catalogResult, 1)
		channels[i] = out
		go func() { result, err := a.listSite(ctx, site); out <- catalogResult{result, err} }()
	}
	all := []room{}
	seen := map[string]bool{}
	success := false
	for _, out := range channels {
		result := <-out
		if result.err == nil {
			success = true
		}
		for _, item := range result.rooms {
			id := path.Base(item.URL)
			if !seen[id] {
				seen[id] = true
				all = append(all, item)
			}
		}
	}
	if !success && len(all) == 0 {
		fail(w, http.StatusBadGateway, "直播目录暂不可用，可以刷新或直接添加链接。")
		return
	}
	reply(w, all)
}

func supported(u *url.URL) bool {
	ext := strings.ToLower(path.Ext(u.Path))
	return ext == ".m3u8" || ext == ".mp4" || (sourceHost(u) && roomPath.MatchString(u.Path))
}

func (a *app) resolve(w http.ResponseWriter, r *http.Request) {
	u, err := publicURL(r.URL.Query().Get("url"))
	if err != nil || !supported(u) {
		fail(w, 400, "支持海星房间和 HTTPS 的 M3U8、MP4 直链。")
		return
	}
	ref, title := "", "直播链接"
	if roomPath.MatchString(u.Path) {
		data, err := a.page(r.Context(), u.String())
		if err != nil {
			fail(w, 502, "读取直播间失败。")
			return
		}
		info := data.Props.Page
		if !info.CanPlay || info.Replay || info.Detail.Status != 1 {
			fail(w, 404, "这间房间暂时没有公开直播。")
			return
		}
		ref = u.String()
		title = info.Detail.Title
		var address *url.URL
		for _, key := range []string{"sd_m3u8", "sd_hls", "ori_m3u8", "ori_hls", "ld_m3u8", "hd_m3u8"} {
			if candidate, parseErr := publicURL(info.Detail.Address[key]); parseErr == nil &&
				strings.EqualFold(path.Ext(candidate.Path), ".m3u8") {
				address = candidate
				break
			}
		}
		if address == nil {
			fail(w, 404, "当前房间没有可用的 HLS 线路。")
			return
		}
		u = address
	}
	reply(w, map[string]string{"title": title, "kind": strings.ToLower(path.Ext(u.Path)), "media": a.mediaURL(u, ref)})
}

func (a *app) mediaURL(u *url.URL, ref string) string {
	params := url.Values{"src": {base64.RawURLEncoding.EncodeToString([]byte(u.String()))}}
	if ref != "" {
		params.Set("ref", ref)
	}
	return a.token + "/api/media?" + params.Encode()
}

func (a *app) rewriteManifest(base *url.URL, body string, ref string) string {
	rewrite := func(value string) string {
		u, err := base.Parse(value)
		if err != nil {
			return value
		}
		valid, err := publicURL(u.String())
		if err != nil {
			return value
		}
		return a.mediaURL(valid, ref)
	}
	lines := strings.Split(body, "\n")
	for i, line := range lines {
		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}
		if strings.HasPrefix(line, "#") {
			lines[i] = attributeURI.ReplaceAllStringFunc(line, func(attribute string) string {
				return `URI="` + rewrite(attribute[5:len(attribute)-1]) + `"`
			})
		} else {
			lines[i] = rewrite(line)
		}
	}
	return strings.Join(lines, "\n")
}

func (a *app) media(w http.ResponseWriter, r *http.Request) {
	value, err := base64.RawURLEncoding.DecodeString(r.URL.Query().Get("src"))
	u, parseErr := publicURL(string(value))
	if err != nil || parseErr != nil {
		fail(w, 400, "媒体地址无效。")
		return
	}
	ref := r.URL.Query().Get("ref")
	if parsed, err := publicURL(ref); err != nil || !sourceHost(parsed) {
		ref = ""
	}
	response, err := a.fetch(r.Context(), u, ref, r.Header.Get("Range"))
	if err != nil {
		fail(w, 502, "媒体连接失败。")
		return
	}
	defer response.Body.Close()
	if response.StatusCode != 200 && response.StatusCode != 206 {
		fail(w, 502, "媒体源暂不可用。")
		return
	}
	content := strings.ToLower(response.Header.Get("Content-Type"))
	full := response.Request.URL
	if strings.EqualFold(path.Ext(full.Path), ".m3u8") || strings.Contains(content, "mpegurl") {
		body, err := io.ReadAll(io.LimitReader(response.Body, 2<<20))
		if err != nil || !strings.HasPrefix(string(body), "#EXTM3U") {
			fail(w, 502, "无法读取直播播放列表。")
			return
		}
		w.Header().Set("Content-Type", "application/vnd.apple.mpegurl")
		io.WriteString(w, a.rewriteManifest(full, string(body), ref))
		return
	}
	if strings.HasPrefix(content, "text/") || strings.Contains(content, "html") || strings.Contains(content, "javascript") {
		fail(w, 415, "这个地址没有返回可播放媒体。")
		return
	}
	typeValue := "application/octet-stream"
	if strings.HasPrefix(content, "video/") || strings.HasPrefix(content, "audio/") {
		typeValue = content
	}
	w.Header().Set("Content-Type", typeValue)
	for _, name := range []string{"Content-Length", "Content-Range", "Accept-Ranges"} {
		if value := response.Header.Get(name); value != "" {
			w.Header().Set(name, value)
		}
	}
	w.WriteHeader(response.StatusCode)
	io.Copy(w, response.Body)
}

func (a *app) readFavorites(w http.ResponseWriter, r *http.Request) {
	a.favoritesMu.Lock()
	defer a.favoritesMu.Unlock()
	data, err := os.ReadFile(a.favoritesPath)
	if os.IsNotExist(err) {
		reply(w, []bookmark{})
		return
	}
	var values []bookmark
	if err != nil || json.Unmarshal(data, &values) != nil {
		fail(w, 500, "读取本地收藏失败。")
		return
	}
	reply(w, values)
}

func (a *app) writeFavorites(w http.ResponseWriter, r *http.Request) {
	a.favoritesMu.Lock()
	defer a.favoritesMu.Unlock()
	values := []bookmark{}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 250000)).Decode(&values); err != nil || len(values) > 100 {
		fail(w, 400, "收藏内容无效或已超过 100 条。")
		return
	}
	for _, item := range values {
		u, err := publicURL(item.URL)
		if err != nil || !supported(u) || len([]rune(item.Name)) > 80 {
			fail(w, 400, "收藏链接或名称无效。")
			return
		}
	}
	if err := storeFavorites(a.favoritesPath, values); err != nil {
		fail(w, 500, "无法保存本地收藏。")
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

func storeFavorites(file string, values []bookmark) error {
	dir := filepath.Dir(file)
	if err := os.MkdirAll(dir, 0700); err != nil {
		return err
	}
	temp, err := os.CreateTemp(dir, ".favorites-*")
	if err != nil {
		return err
	}
	defer os.Remove(temp.Name())
	encodeErr := json.NewEncoder(temp).Encode(values)
	closeErr := temp.Close()
	if encodeErr != nil {
		return encodeErr
	}
	if closeErr != nil {
		return closeErr
	}
	return os.Rename(temp.Name(), file)
}

func reply(w http.ResponseWriter, value any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	json.NewEncoder(w).Encode(value)
}

func fail(w http.ResponseWriter, code int, message string) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(code)
	json.NewEncoder(w).Encode(map[string]string{"error": message})
}
