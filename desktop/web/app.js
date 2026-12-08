"use strict";

const el = id => document.getElementById(id);
const state = { view:"channels", sport:"", rooms:[], favorites:[], loaded:false, stream:null, videoRequest:0 };

async function request(path, options) {
    const response = await fetch(path, options);
    if (response.status === 204) return;
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || "请求失败");
    return data;
}

function status(message) { el("status").textContent = message; }

function browserButton(label, action) {
    const button = document.createElement("button");
    button.type = "button";
    button.textContent = label;
    button.addEventListener("click", action);
    return button;
}

function render() {
    const live = state.view === "channels";
    el("page-title").textContent = live ? "正在播出" : "我的收藏";
    el("channels").classList.toggle("selected", live);
    el("favorites").classList.toggle("selected", !live);
    el("filters").hidden = !live;
    el("refresh").hidden = !live;
    const items = live ? state.rooms.filter(room => !state.sport || room.sport === state.sport) : state.favorites;
    el("list").replaceChildren(...items.map(item => {
        const article = document.createElement("article");
        article.className = "card";
        const kind = document.createElement("small");
        kind.textContent = live ? item.sport + " · 海星体育" : "已收藏";
        const title = document.createElement("h2");
        title.textContent = item.title || item.name || "直播链接";
        const actions = document.createElement("div");
        actions.className = "actions";
        if (item.anchor) {
            const host = document.createElement("span");
            host.textContent = item.anchor;
            actions.append(host);
        }
        actions.append(browserButton("播放", () => play(item.url)));
        actions.append(live
            ? browserButton("收藏", () => addFavorite(item.url,item.anchor || item.title))
            : browserButton("移除", () => saveFavorites(state.favorites.filter(saved => saved.url !== item.url))));
        article.append(kind,title,actions);
        return article;
    }));
    status(live ? (state.loaded ? `${items.length} 个直播间` : "正在读取频道…")
        : items.length ? `${items.length} 个收藏` : "添加直播链接后可以收藏。");
}

async function refresh() {
    el("refresh").disabled = true;
    status("正在读取频道…");
    try {
        state.rooms = await request("api/rooms");
        state.loaded = true;
        render();
    } catch(error) { status(error.message); }
    finally { el("refresh").disabled = false; }
}

async function saveFavorites(items) {
    try {
        await request("api/favorites", {
            method:"PUT",headers:{"Content-Type":"application/json"},body:JSON.stringify(items)
        });
        state.favorites = items;
        render();
    } catch(error) { status(error.message); }
}

function addFavorite(url,name) {
    if (state.favorites.some(item => item.url === url)) { status("已在收藏中。"); return; }
    return saveFavorites([...state.favorites,{url,name:name || "直播链接"}]);
}

function stopVideo() {
    state.videoRequest++;
    if (state.stream) {
        state.stream.destroy();
        state.stream = null;
    }
    const video = el("video");
    video.pause();
    video.removeAttribute("src");
    video.load();
    el("player").hidden = true;
}

async function play(link) {
    stopVideo();
    const requestID = state.videoRequest;
    status("正在连接直播…");
    try {
        const result = await request("api/resolve?url="+encodeURIComponent(link));
        if (requestID !== state.videoRequest) return;
        const video = el("video");
        el("video-title").textContent = result.title || "直播";
        el("player").hidden = false;
        if (result.kind === ".m3u8" && !video.canPlayType("application/vnd.apple.mpegurl")) {
            if (!window.Hls || !window.Hls.isSupported()) throw new Error("当前浏览器不支持 HLS 播放，请使用较新版本的 Edge 或 Chrome。");
            const stream = new Hls();
            state.stream = stream;
            stream.on(Hls.Events.ERROR, (event,data) => { if (data.fatal) status("直播连接中断，可以重试。"); });
            stream.attachMedia(video);
            stream.loadSource(result.media);
            stream.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
        } else {
            video.src = result.media;
            video.play().catch(() => {});
        }
        el("player").scrollIntoView({behavior:"smooth",block:"start"});
        status("");
    } catch(error) {
        if (requestID === state.videoRequest) status(error.message);
    }
}

el("channels").addEventListener("click", () => { state.view = "channels"; render(); });
el("favorites").addEventListener("click", () => { state.view = "favorites"; render(); });
el("refresh").addEventListener("click",refresh);
el("filters").addEventListener("click", event => {
    const button = event.target.closest("button[data-sport]");
    if (!button) return;
    state.sport = button.dataset.sport;
    for (const item of el("filters").querySelectorAll("button")) item.classList.toggle("selected",item === button);
    render();
});
el("show-add").addEventListener("click", () => {
    el("add-form").hidden = !el("add-form").hidden;
    if (!el("add-form").hidden) el("link").focus();
});
el("add-form").addEventListener("submit", event => {
    event.preventDefault();
    play(el("link").value.trim());
});
el("save-link").addEventListener("click", () => {
    if (el("add-form").reportValidity()) addFavorite(el("link").value.trim(),el("name").value.trim());
});
el("close-player").addEventListener("click",stopVideo);
el("quit").addEventListener("click", async () => {
    try {
        await request("api/quit",{method:"POST"});
        stopVideo();
        document.querySelector("main").replaceChildren(document.createTextNode("映栖台已退出，可以关闭此页面。"));
    } catch(error) { status(error.message); }
});
request("api/favorites").then(data => {
    state.favorites = data;
    if (state.view === "favorites") render();
}).catch(error => status(error.message));
render();
refresh();
