#!/bin/bash
# Off-screen client helper: start | stop | shot <file> | click <x> <y> | move <x> <y> | key <name> | type <text>
cd "$(dirname "$0")/.."; export DISPLAY=:77
PRISM=${PRISM:-$HOME/.var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher}
case "$1" in
 start) pkill -f -- "--username[ ]Tester"; while pgrep -f -- "--username[ ]Tester" >/dev/null; do sleep 1; done
   n=$(grep -c "Tester joined" run/server/run.log)
   LIBGL_ALWAYS_SOFTWARE=1 SDL_VIDEODRIVER=x11 setsid nohup python3 -I tools/client.py "$PRISM" "$HOME/.sdkman/candidates/java/25-tem/bin/java" 127.0.0.1:25590 > run/client.log 2>&1 &
   for i in $(seq 90); do sleep 1; [ "$(grep -c "Tester joined" run/server/run.log)" -gt "$n" ] && break; done; sleep 4; tail -2 run/server/run.log;;
 stop) pkill -f -- "--username[ ]Tester";;
 shot) import -window root "$2";;
 move) xdotool mousemove "$2" "$3";;
 click) xdotool mousemove "$2" "$3"; sleep 0.2; xdotool click 1;;
 key) xdotool key "$2";;
 type) xdotool type --delay 40 "$2";;
esac
