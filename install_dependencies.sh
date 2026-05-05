#!/usr/bin/env bash
# install_dependencies.sh — provisions everything Michel needs to build and run.
#
# Idempotent: rerun safely. Detects what's already installed and only adds the missing pieces.
# Targets macOS (Homebrew) and Linux (apt/dnf — best effort, falls back to manual instructions).
#
# Installs:
#   - Homebrew (macOS only, if missing)
#   - Java 25 (Eclipse Temurin)
#   - just (the task runner; one of Michel's optional command targets)
#
# Doesn't install harbor — that's a separate workflow-specific binary you provide separately.

set -euo pipefail

# --- helpers -----------------------------------------------------------------

c_red()   { printf '\033[1;31m%s\033[0m\n' "$*" >&2; }
c_green() { printf '\033[1;32m%s\033[0m\n' "$*" >&2; }
c_blue()  { printf '\033[1;34m%s\033[0m\n' "$*" >&2; }

step() { c_blue "::: $*"; }
ok()   { c_green "✓ $*"; }
err()  { c_red "✗ $*"; }

have() { command -v "$1" >/dev/null 2>&1; }

os=$(uname -s)

# --- Homebrew (macOS) --------------------------------------------------------

ensure_brew_macos() {
    if have brew; then ok "Homebrew already installed ($(brew --version | head -1))"; return; fi
    step "Installing Homebrew..."
    /bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"
    # Re-source PATH for Apple Silicon
    if [[ -x /opt/homebrew/bin/brew ]]; then
        eval "$(/opt/homebrew/bin/brew shellenv)"
    fi
    ok "Homebrew installed"
}

# --- Java 25 -----------------------------------------------------------------

# Detect whether a JDK 25 is on the machine. macOS uses /usr/libexec/java_home;
# Linux uses update-alternatives or just probes the JAVA_HOME / `java -version` output.
java25_present() {
    if [[ "$os" == "Darwin" ]]; then
        /usr/libexec/java_home -v 25 >/dev/null 2>&1
    else
        if have java; then
            local v
            v=$(java -version 2>&1 | head -1 | awk -F\" '{print $2}')
            [[ "$v" == 25* ]]
        else
            return 1
        fi
    fi
}

ensure_java25() {
    if java25_present; then
        if [[ "$os" == "Darwin" ]]; then
            ok "Java 25 already installed at $(/usr/libexec/java_home -v 25)"
        else
            ok "Java 25 already on PATH ($(java -version 2>&1 | head -1))"
        fi
        return
    fi
    step "Installing Java 25 (Eclipse Temurin)..."
    case "$os" in
        Darwin)
            brew install --cask temurin@25
            ok "Java 25 installed at $(/usr/libexec/java_home -v 25)"
            ;;
        Linux)
            if have apt-get; then
                # Adoptium apt repo
                sudo apt-get update
                sudo apt-get install -y wget apt-transport-https gpg
                wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public \
                    | sudo gpg --dearmor -o /etc/apt/trusted.gpg.d/adoptium.gpg
                echo "deb https://packages.adoptium.net/artifactory/deb $(awk -F= '/^VERSION_CODENAME/{print$2}' /etc/os-release) main" \
                    | sudo tee /etc/apt/sources.list.d/adoptium.list >/dev/null
                sudo apt-get update
                sudo apt-get install -y temurin-25-jdk
                ok "Java 25 installed via apt"
            elif have dnf; then
                sudo dnf install -y temurin-25-jdk || {
                    err "dnf install failed — set up the Adoptium dnf repo first: https://adoptium.net/installation/linux/"
                    exit 1
                }
                ok "Java 25 installed via dnf"
            else
                err "no apt/dnf detected — install Java 25 manually from https://adoptium.net"
                exit 1
            fi
            ;;
        *)
            err "unsupported OS '$os' — install Java 25 manually from https://adoptium.net"
            exit 1
            ;;
    esac
}

# --- just (task runner) ------------------------------------------------------

ensure_just() {
    if have just; then ok "just already installed ($(just --version))"; return; fi
    step "Installing just..."
    case "$os" in
        Darwin) brew install just ;;
        Linux)
            if have apt-get; then
                sudo apt-get install -y just || {
                    # fallback to cargo-binstall or upstream installer if apt doesn't have it
                    err "apt didn't have 'just' — try: cargo install just  OR  see https://github.com/casey/just#installation"
                    exit 1
                }
            elif have dnf; then
                sudo dnf install -y just
            else
                err "install 'just' manually: https://github.com/casey/just#installation"
                exit 1
            fi
            ;;
    esac
    ok "just installed ($(just --version))"
}

# --- main --------------------------------------------------------------------

step "Detected OS: $os"

case "$os" in
    Darwin) ensure_brew_macos ;;
esac

ensure_java25
ensure_just

step "All dependencies satisfied."
echo
echo "Next: cd $(dirname "$0") && ./start.sh"
