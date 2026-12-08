//go:build windows

package main

import (
	"errors"
	"os"
	"path/filepath"
	"runtime"
	"unsafe"

	"github.com/jchv/go-webview2"
	"github.com/jchv/go-webview2/webviewloader"
	"golang.org/x/sys/windows"
)

func runNativeWindow(address string, quit <-chan struct{}) error {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	if version, err := webviewloader.GetInstalledVersion(); err != nil || version == "" {
		return errors.New("请先安装 Microsoft Edge WebView2 Runtime，再打开映栖台。")
	}
	cache, err := os.UserCacheDir()
	if err != nil {
		return err
	}
	profile := filepath.Join(cache, "YingqiTV", "WebView2")
	if err := os.MkdirAll(profile, 0700); err != nil {
		return err
	}

	window := webview2.NewWithOptions(webview2.WebViewOptions{
		AutoFocus: true,
		DataPath:  profile,
		WindowOptions: webview2.WindowOptions{
			Title:  "映栖台",
			Width:  1040,
			Height: 680,
		},
	})
	if window == nil {
		return errors.New("无法打开映栖台窗口。请确认已安装 Microsoft Edge WebView2 Runtime。")
	}
	window.SetSize(520, 410, webview2.HintMin)
	window.Navigate(address)

	finished := make(chan struct{})
	closeRequested := make(chan struct{})
	go func() {
		defer close(closeRequested)
		select {
		case <-quit:
			window.Destroy()
		case <-finished:
		}
	}()
	window.Run()
	close(finished)
	<-closeRequested
	return nil
}

func reportStartupError(err error) {
	user32 := windows.NewLazySystemDLL("user32.dll")
	message := user32.NewProc("MessageBoxW")
	title, _ := windows.UTF16PtrFromString("映栖台启动失败")
	body, _ := windows.UTF16PtrFromString(err.Error())
	message.Call(0, uintptr(unsafe.Pointer(body)), uintptr(unsafe.Pointer(title)), 0x10)
}
