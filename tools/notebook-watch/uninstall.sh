#!/bin/zsh
# Removes the notebook-watch LaunchAgent, the program and its queue.
label=de.maass.notebook-watch
launchctl bootout gui/$UID/$label 2>/dev/null || true
rm -f $HOME/Library/LaunchAgents/$label.plist $HOME/.local/bin/notebook-watch
rm -rf "$HOME/Library/Application Support/notebook-watch"
echo "notebook-watch entfernt. (Protokoll: ~/Library/Logs/notebook-watch.log, kann gelöscht werden.)"
