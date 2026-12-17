#!/usr/bin/env bash
# TrapWatch Java setup for Linux and macOS.
# Downloads Eclipse Temurin JDK 17 into ~/.jdks/temurin-17 when it is missing,
# then sets JAVA_HOME and PATH for this shell.
#
#   source ./setup-java.sh            set JAVA_HOME in your current shell
#   ./setup-java.sh --build           download, then run ./gradlew assembleDebug
#   ./setup-java.sh --install         download and keep JAVA_HOME for new terminals
#
# Set TRAPWATCH_JDK_DIR to install the JDK in another folder.

_tw_setup_java() {
  local jdk_dir="${TRAPWATCH_JDK_DIR:-$HOME/.jdks/temurin-17}"
  local build=0 install=0
  local arg
  for arg in "$@"; do
    case "$arg" in
      --build) build=1 ;;
      --install) install=1 ;;
      -h|--help)
        echo "Usage: source ./setup-java.sh | ./setup-java.sh [--build] [--install]"
        return 0
        ;;
    esac
  done

  _tw_is_17() {
    [ -n "$1" ] && [ -x "$1/bin/java" ] && "$1/bin/java" -version 2>&1 | grep -q '"17\.'
  }

  if _tw_is_17 "$JAVA_HOME"; then
    echo "JAVA_HOME is already JDK 17: $JAVA_HOME"
  else
    if ! _tw_is_17 "$jdk_dir"; then
      local os arch url tmp
      case "$(uname -s)" in
        Linux) os=linux ;;
        Darwin) os=mac ;;
        *) echo "Unsupported system: $(uname -s). Install JDK 17 by hand: https://adoptium.net/temurin/releases/?version=17"; return 1 ;;
      esac
      case "$(uname -m)" in
        x86_64|amd64) arch=x64 ;;
        aarch64|arm64) arch=aarch64 ;;
        *) echo "Unsupported CPU: $(uname -m). Install JDK 17 by hand: https://adoptium.net/temurin/releases/?version=17"; return 1 ;;
      esac
      url="https://api.adoptium.net/v3/binary/latest/17/ga/$os/$arch/jdk/hotspot/normal/eclipse"
      tmp="$(mktemp -d)"
      echo "Downloading JDK 17 (Temurin) for $os/$arch ..."
      if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 2 -o "$tmp/jdk.tar.gz" "$url" || { echo "Download failed."; rm -rf "$tmp"; return 1; }
      elif command -v wget >/dev/null 2>&1; then
        wget -O "$tmp/jdk.tar.gz" "$url" || { echo "Download failed."; rm -rf "$tmp"; return 1; }
      else
        echo "Need curl or wget to download. Install one, or install JDK 17 by hand."
        rm -rf "$tmp"
        return 1
      fi
      echo "Unpacking to $jdk_dir ..."
      tar -xzf "$tmp/jdk.tar.gz" -C "$tmp" || { echo "Unpack failed."; rm -rf "$tmp"; return 1; }
      local inner
      inner="$(find "$tmp" -maxdepth 1 -type d -name 'jdk-17*' | head -n 1)"
      if [ -z "$inner" ]; then
        echo "Unpack failed: no jdk-17 folder in the download."
        rm -rf "$tmp"
        return 1
      fi
      mkdir -p "$(dirname "$jdk_dir")"
      rm -rf "$jdk_dir"
      mv "$inner" "$jdk_dir"
      rm -rf "$tmp"
      _tw_is_17 "$jdk_dir" || { echo "JDK 17 check failed in $jdk_dir."; return 1; }
      echo "JDK 17 installed in $jdk_dir"
    fi
    export JAVA_HOME="$jdk_dir"
  fi

  case ":$PATH:" in
    *":$JAVA_HOME/bin:"*) ;;
    *) export PATH="$JAVA_HOME/bin:$PATH" ;;
  esac
  echo "JAVA_HOME=$JAVA_HOME"
  java -version 2>&1 | head -n 1

  if [ "$install" = "1" ]; then
    local rc="$HOME/.bashrc"
    [ -n "$ZSH_VERSION" ] && rc="$HOME/.zshrc"
    if grep -q "TRAPWATCH_JAVA_HOME" "$rc" 2>/dev/null; then
      echo "JAVA_HOME is already saved in $rc"
    else
      {
        echo ""
        echo "# TrapWatch JDK 17"
        echo "export JAVA_HOME=\"$JAVA_HOME\" # TRAPWATCH_JAVA_HOME"
        echo 'case ":$PATH:" in *":$JAVA_HOME/bin:"*) ;; *) export PATH="$JAVA_HOME/bin:$PATH" ;; esac'
      } >> "$rc"
      echo "Saved JAVA_HOME to $rc. Open a new terminal to use it."
    fi
  fi

  if [ "$build" = "1" ]; then
    local here
    here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
    ( cd "$here" && ./gradlew assembleDebug ) || return 1
    echo "APK: $here/app/build/outputs/apk/debug/app-debug.apk"
  fi
}

# Run in this shell when sourced; run in a child shell when executed.
if [ -n "${BASH_SOURCE:-}" ] && [ "${BASH_SOURCE[0]}" != "$0" ]; then
  _tw_setup_java "$@"
else
  _tw_setup_java "$@"
  exit $?
fi
