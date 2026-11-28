#!/usr/bin/env sh
# Ryu3D Installer for macOS and Linux.
set -e
cd "$(dirname "$0")"

echo "=========================================="
echo "  Ryu3D Installer"
echo "=========================================="
echo ""

if [ -f "LICENSE" ]; then
    cat LICENSE
    echo ""
fi

printf "Do you accept the Ryu3D License & Terms Agreement? [y/N]: "
read -r answer
case "$answer" in
    [yY]|[yY][eE][sS]) ;;
    *)
        echo "Installation cancelled. Terms were not accepted."
        exit 1
        ;;
esac

if ! command -v java >/dev/null 2>&1; then
    echo "Error: Java 25 is required. Install JDK 25 (e.g. from adoptium.net) and re-run."
    exit 1
fi
if ! command -v mvn >/dev/null 2>&1; then
    echo "Error: Apache Maven is required. On macOS, run: brew install maven"
    exit 1
fi

mkdir -p saves
cat > saves/update.properties <<EOF
# Ryu3D update preferences
autoCheck=true
termsAccepted=true
EOF

chmod +x engine
echo ""
echo "Installing Ryu3D into your local Maven repository..."
./engine install

echo ""
echo "Installation complete! Launching Ryu3D Project Hub..."
exec ./engine hub
