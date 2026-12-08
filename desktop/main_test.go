package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"net/url"
	"path/filepath"
	"strings"
	"testing"
)

func TestPublicAddresses(t *testing.T) {
	for _, ip := range []string{"127.0.0.1", "10.1.2.3", "169.254.169.254", "100.64.1.2", "fd00::1", "64:ff9b::7f00:1"} {
		if isPublic(netip.MustParseAddr(ip)) {
			t.Errorf("unexpected network access to %s", ip)
		}
	}
	if !isPublic(netip.MustParseAddr("8.8.8.8")) {
		t.Fatal("public address not accepted")
	}
	for _, raw := range []string{"http://example.com/demo.mp4", "https://x@example.com/a.m3u8", "https://example.com:8443/a.m3u8"} {
		if _, err := publicURL(raw); err == nil {
			t.Errorf("invalid media URL accepted: %s", raw)
		}
	}
}

func TestRewritePlaylist(t *testing.T) {
	a := app{token: "/test"}
	base, _ := url.Parse("https://example.com/live/playlist.m3u8")
	body := "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:2.0,\nsegments/1.ts\n"
	got := a.rewriteManifest(base, body, "")
	for _, actual := range []string{
		a.mediaURL(base.ResolveReference(&url.URL{Path: "init.mp4"}), ""),
		a.mediaURL(base.ResolveReference(&url.URL{Path: "segments/1.ts"}), ""),
		"#EXTINF:2.0,",
	} {
		if !strings.Contains(got, actual) {
			t.Fatalf("missing %q in %q", actual, got)
		}
	}
}

func TestLocalBookmarks(t *testing.T) {
	a := &app{token: "/test", favoritesPath: filepath.Join(t.TempDir(), "favorites.json")}
	routes := a.routes("127.0.0.1:1234")
	put := func(origin string) *httptest.ResponseRecorder {
		r := httptest.NewRequest(http.MethodPut, "http://127.0.0.1:1234/test/api/favorites",
			strings.NewReader(`[{"url":"https://example.com/video.mp4","name":"直播"}]`))
		r.Header.Set("Origin", origin)
		w := httptest.NewRecorder()
		routes.ServeHTTP(w, r)
		return w
	}
	if got := put("https://example.com"); got.Code != http.StatusForbidden {
		t.Fatalf("unexpected origin status %d", got.Code)
	}
	if got := put("http://127.0.0.1:1234"); got.Code != http.StatusNoContent {
		t.Fatalf("save returned %d: %s", got.Code, got.Body.String())
	}
	w := httptest.NewRecorder()
	routes.ServeHTTP(w, httptest.NewRequest(http.MethodGet, "http://127.0.0.1:1234/test/api/favorites", nil))
	var entries []bookmark
	if err := json.Unmarshal(w.Body.Bytes(), &entries); err != nil || len(entries) != 1 || entries[0].Name != "直播" {
		t.Fatalf("unexpected saved favorites: %s", w.Body.String())
	}
}
