# 可通过 make GO=/path/to/go 指定 go.mod 对应的工具链
GO ?= go
BINDIR := $(CURDIR)/bin
CMDDIR := $(CURDIR)/src/cmd

# Shared clean/i18n prerequisites and output paths must not race under make -j.
.NOTPARALLEL:

ifndef BuildTime
BuildTime := $(shell date '+%Y-%m-%d.%H:%M:%S%Z')
endif
ifndef GitCommit
GitCommit := $(shell git rev-parse HEAD)
endif
# 出包时通过变量写入为具体的版本号，需要符合如下写法
AGENT_VERSION=v0.0.0-beta.0
# 代码签名校验信任锚，出包时通过命令行传入，例如：
#   make build_windows WIN_CERT_ORG="Tencent xxxxx"
#   make build_macos   MACOS_TEAM_ID="ABCD123456"
# 为空时 daemon/agent 将跳过签名校验（仅用于开发/社区构建）
WIN_CERT_ORG ?=
MACOS_TEAM_ID ?=
# -trimpath: 将编译时记录到二进制中的源码文件路径去掉构建机绝对路径前缀，
# 使堆栈/错误日志显示相对于 module 的短路径（github.com/TencentBlueKing/bk-ci/agent/...），
# 同时避免泄露构建机器目录结构。
BUILD_FLAGS := -trimpath -ldflags="-w -s -X github.com/TencentBlueKing/bk-ci/agent/src/pkg/config.BuildTime=$(BuildTime) \
-X github.com/TencentBlueKing/bk-ci/agent/src/pkg/config.GitCommit=$(GitCommit) -X github.com/TencentBlueKing/bk-ci/agent/src/pkg/config.AgentVersion=$(AGENT_VERSION) \
-X 'github.com/TencentBlueKing/bk-ci/agent/src/pkg/config.WinCertOrgName=$(WIN_CERT_ORG)' \
-X 'github.com/TencentBlueKing/bk-ci/agent/src/pkg/config.MacosTeamId=$(MACOS_TEAM_ID)'"

# 编译外部出包版本时需要设置当前变量为out
BUILD_OUT_TAG=out

format:
	bash scripts/fmt.sh

test: test-unit

.PHONY: test-unit
test-unit:
	@echo
	@echo "==> Running unit tests <=="
	GO111MODULE=on $(GO) test -tags=${BUILD_OUT_TAG} -run . ./...

# 相对于代码生成器的位置
I18N_DIR := "../../../../../../support-files/i18n/agent/"

i18nfilegen: 
	I18N_DIR=${I18N_DIR} $(GO) generate -x src/pkg/i18n/i18n.go

# Linux 构建机执行 all，macOS 构建机执行 macos。
all: linux windows

linux: build_linux build_linux_arm64 build_linux_mips64 build_linux_loong64

windows: build_windows build_windows_386

macos: build_macos build_macos_arm64

macos_no_cgo: build_macos_no_cgo build_macos_arm64_no_cgo

build_linux: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_linux $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_linux $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_linux $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_linux_arm64: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_linux_arm64 $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_linux_arm64 $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_linux_arm64 $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_linux_mips64: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=mips64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_linux_mips64 $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=mips64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_linux_mips64 $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=mips64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_linux_mips64 $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_linux_loong64: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=loong64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_linux_loong64 $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=loong64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_linux_loong64 $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=linux GOARCH=loong64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_linux_loong64 $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)

build_macos: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_macos $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_macos $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_macos $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_macos_arm64: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_macos_arm64 $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_macos_arm64 $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=1 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_macos_arm64 $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)

# 交叉编译 macOS 开发版本时可关闭 CGO。
build_macos_no_cgo: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_macos $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_macos $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_macos $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_macos_arm64_no_cgo: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_macos_arm64 $(CMDDIR)/daemon/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_macos_arm64 $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_macos_arm64 $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)

build_windows: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon.exe $(CMDDIR)/daemon/
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent.exe $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=amd64 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader.exe $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)
build_windows_386: test clean i18nfilegen
	mkdir -p $(BINDIR)
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=386 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsDaemon_386.exe $(CMDDIR)/daemon/
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=386 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/devopsAgent_386.exe $(CMDDIR)/agent/main.go
	GO111MODULE=on CGO_ENABLED=0 GOOS=windows GOARCH=386 $(GO) build -tags=${BUILD_OUT_TAG} ${BUILD_FLAGS} -o $(BINDIR)/upgrader_386.exe $(CMDDIR)/upgrader/main.go
	ls -la $(BINDIR)

clean:
	mkdir -p $(BINDIR)
	for file in "$(BINDIR)"/*; do if [ -f "$$file" ]; then rm -f "$$file"; fi; done
