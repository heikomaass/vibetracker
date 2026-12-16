#!/bin/zsh
# Installs notebook-watch as a LaunchAgent: reports lock/unlock/sleep of this Mac to ntfy.
# Usage: ./install.sh <topic> [server]   (the command is shown in the app under Einstellungen)
set -euo pipefail

topic=${1:-}
server=${2:-https://ntfy.sh}
if [[ ! $topic =~ '^[-_A-Za-z0-9]{1,64}$' ]]; then
  echo "Aufruf: ./install.sh <thema> [server]  – das Thema steht in der App unter Einstellungen."
  exit 2
fi
if ! xcrun --find swiftc >/dev/null 2>&1; then
  echo "swiftc fehlt. Bitte die Command Line Tools installieren: xcode-select --install"
  exit 1
fi

label=de.maass.notebook-watch
dir=${0:A:h}
bin=$HOME/.local/bin/notebook-watch
plist=$HOME/Library/LaunchAgents/$label.plist

echo "Kompiliere notebook-watch …"
mkdir -p ${bin:h} $HOME/Library/LaunchAgents $HOME/Library/Logs
xcrun swiftc -O "$dir/NotebookWatch.swift" -o "$bin"

launchctl bootout gui/$UID/$label 2>/dev/null || true
cat > $plist <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>$label</string>
  <key>ProgramArguments</key>
  <array>
    <string>$bin</string>
    <string>$topic</string>
    <string>$server</string>
  </array>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>ProcessType</key><string>Background</string>
  <key>StandardErrorPath</key><string>$HOME/Library/Logs/notebook-watch.log</string>
</dict>
</plist>
PLIST
launchctl bootstrap gui/$UID $plist

echo "Fertig. notebook-watch läuft und startet bei jeder Anmeldung automatisch."
echo "Test:      $bin --test unlocked $topic $server"
echo "Protokoll: ~/Library/Logs/notebook-watch.log"
