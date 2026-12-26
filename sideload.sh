#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RELEASE_APK="$SCRIPT_DIR/app/build/outputs/apk/release/app-release.apk"
DEBUG_APK="$SCRIPT_DIR/app/build/outputs/apk/debug/app-debug.apk"
APP_COMPONENT="com.pixeldsp.audio/.MainActivity"

if [[ "${1:-}" == "--build" ]]; then
    echo "Building Pixel Audio DSP Debug APK..."
    (cd "$SCRIPT_DIR" && ./gradlew --no-daemon --max-workers=1 assembleDebug)
elif [[ "${1:-}" == "--release" ]]; then
    echo "Building Pixel Audio DSP Release APK..."
    (cd "$SCRIPT_DIR" && ./gradlew --no-daemon --max-workers=1 assembleRelease)
fi

if [[ -f "$RELEASE_APK" && "${1:-}" != "--build" ]]; then
    APK_PATH="$RELEASE_APK"
    APK_VARIANT="release"
elif [[ -f "$DEBUG_APK" ]]; then
    APK_PATH="$DEBUG_APK"
    APK_VARIANT="debug"
else
    echo "Error: No built APK found."
    echo "Run: ./sideload.sh --build"
    exit 1
fi

if ! command -v adb >/dev/null 2>&1; then
    echo "Error: 'adb' is not in PATH. Check ANDROID_HOME/platform-tools."
    exit 1
fi

APK_SIZE="$(du -h "$APK_PATH" | cut -f1)"
echo "=================================================="
echo "  Pixel Audio DSP Sideloader ($APK_VARIANT, $APK_SIZE)"
echo "=================================================="

while true; do
    mapfile -t LINES < <(adb devices -l | tail -n +2 | grep -v '^[[:space:]]*$')

    if [[ ${#LINES[@]} -eq 0 ]]; then
        echo ""
        echo "No ADB devices detected."
        echo "Plug in a Pixel with USB debugging enabled (or connect wirelessly), then press Enter to refresh (or 'q' to quit):"
        read -r ans
        [[ "$ans" == "q" || "$ans" == "Q" ]] && exit 0
        continue
    fi

    echo ""
    echo "Connected devices:"
    SERIALS=()
    STATES=()
    LABELS=()
    i=1
    for line in "${LINES[@]}"; do
        serial="$(echo "$line" | awk '{print $1}')"
        state="$(echo "$line" | awk '{print $2}')"
        model="$(echo "$line" | grep -o 'model:[^ ]*' | cut -d: -f2 | tr '_' ' ' || true)"
        if [[ "$serial" == emulator-* ]]; then
            label="Chromebook Plus Android (${model:-Emulator}) [$serial]"
        else
            label="${model:-Android Device} [$serial]"
        fi
        SERIALS+=("$serial")
        STATES+=("$state")
        LABELS+=("$label")
        if [[ "$state" == "device" ]]; then
            echo "  $i) $label  [READY]"
        elif [[ "$state" == "unauthorized" ]]; then
            echo "  $i) $label  [UNAUTHORIZED — tap 'Allow USB debugging' on phone!]"
        else
            echo "  $i) $label  [$state]"
        fi
        ((i++))
    done

    echo "  a) Install on ALL ready devices"
    echo "  r) Refresh device list"
    echo "  q) Quit"
    echo ""
    read -rp "Choose device (number, a, r, or q): " choice

    case "$choice" in
        q|Q)
            exit 0
            ;;
        r|R)
            continue
            ;;
        a|A)
            installed=0
            for idx in "${!SERIALS[@]}"; do
                if [[ "${STATES[$idx]}" == "device" ]]; then
                    echo ""
                    echo "Installing on ${LABELS[$idx]}..."
                    adb -s "${SERIALS[$idx]}" install -r "$APK_PATH"
                    adb -s "${SERIALS[$idx]}" shell am start -n "$APP_COMPONENT" >/dev/null
                    echo "Launched Pixel Audio DSP on ${LABELS[$idx]}!"
                    ((installed++))
                fi
            done
            if [[ $installed -eq 0 ]]; then
                echo "No ready devices found. Authorize USB debugging on the phone and press 'r'."
            else
                echo ""
                echo "Done! Installed on $installed device(s)."
                exit 0
            fi
            ;;
        *)
            if [[ "$choice" =~ ^[0-9]+$ ]] && (( choice >= 1 && choice <= ${#SERIALS[@]} )); then
                idx=$((choice - 1))
                if [[ "${STATES[$idx]}" != "device" ]]; then
                    echo ""
                    echo "Device '${LABELS[$idx]}' is currently '${STATES[$idx]}'."
                    echo "Unlock the phone, tap 'Always allow from this computer' -> Allow, then press 'r' to refresh."
                    continue
                fi
                echo ""
                echo "Installing on ${LABELS[$idx]}..."
                adb -s "${SERIALS[$idx]}" install -r "$APK_PATH"
                adb -s "${SERIALS[$idx]}" shell am start -n "$APP_COMPONENT" >/dev/null
                echo "Success! Pixel Audio DSP is installed and running on ${LABELS[$idx]}."
                exit 0
            else
                echo "Invalid selection. Please pick a number, 'a', 'r', or 'q'."
            fi
            ;;
    esac
done
