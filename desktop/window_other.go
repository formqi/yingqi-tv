//go:build !windows

package main

import (
	"errors"
	"log"
)

func runNativeWindow(string, <-chan struct{}) error {
	return errors.New("独立窗口仅支持 Windows。本地开发可用 --no-open 启动服务。")
}

func reportStartupError(err error) { log.Print(err) }
