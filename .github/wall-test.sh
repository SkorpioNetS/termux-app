set -x
P=com.termux; O=$PWD/shots; mkdir -p $O; A="adb"
$A install -g app/build/outputs/apk/debug/*x86_64.apk || exit 1
$A root; sleep 5; $A wait-for-device
H=/data/data/$P/files/home
pal(){ $A shell "settings put secure theme_customization_overlay_packages '{\"android.theme.customization.system_palette\":\"$1\",\"android.theme.customization.accent_color\":\"$1\",\"android.theme.customization.color_source\":\"preset\",\"android.theme.customization.theme_style\":\"TONAL_SPOT\"}'"; sleep 12; $A shell cmd overlay lookup android android:color/system_accent1_200; }
open(){ $A shell am start -W -n $P/.app.TermuxActivity; sleep 4; }
snap(){ $A exec-out screencap -p > $O/$1.png; }
W=$($A shell wm size | grep -oE '[0-9]+x' | tr -d x); 
cat > /tmp/at.py <<'PY'
import re,sys
t=open('/tmp/u.xml').read(); m=re.search(sys.argv[1]+r'[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]',t); a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)
PY
at(){ $A shell uiautomator dump /sdcard/u.xml >/dev/null; $A pull /sdcard/u.xml /tmp/u.xml >/dev/null; python3 /tmp/at.py "$1"; }
drawer(){ $A shell input tap $(at 'text="☰"'); sleep 2; at new_session_button || { echo "DRAWER DID NOT OPEN"; touch $O/FAILED; }; }
props(){ $A shell "mkdir -p $H/.termux; printf '%s\n' \"extra-keys = [['ESC','CTRL','ALT','TAB','HOME','END','PGUP','PGDN'],['/','-','DRAWER','~','UP','DOWN','LEFT','RIGHT']]\" '$1' > $H/.termux/termux.properties; U=\$(stat -c %U /data/data/$P); chown -R \$U:\$U $H/.termux; restorecon -R $H/.termux"; }
reload(){ $A shell am broadcast -a $P.app.reload_style -p $P; sleep 3; }
ses(){ $A shell dumpsys activity services $P/.app.TermuxService | grep -c ServiceRecord; }
$A shell cmd overlay enable com.android.internal.systemui.navbar.threebutton; sleep 4
open; for i in $(seq 60); do $A shell test -x /data/data/$P/files/usr/bin/bash && break; sleep 3; done; sleep 15; snap 00-first
props ''; pal 1F7FB8; open; reload; snap 01-bold-blue; drawer; snap 02-bold-blue-drawer
# second session from the drawer, then the list
$A shell uiautomator dump /sdcard/u.xml; $A pull /sdcard/u.xml $O/u.xml
B=$(python3 - $O/u.xml <<'PY'
import re,sys
t=open(sys.argv[1]).read(); m=re.search(r'new_session_button"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]',t); a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)
PY
); $A shell input tap $B; sleep 3; $A shell input text "exit%s3"; $A shell input keyevent 66; sleep 2; $A shell input keyevent 111; snap 03-exited; drawer; snap 04-two-sessions; $A shell input tap $((W-60)) 700; sleep 2
pal E2622B; open; snap 05-orange; drawer; snap 06-orange-drawer; $A shell input tap $((W-60)) 700; sleep 2
props 'wallpaper-colors = subtle'; reload; snap 07-subtle; drawer; snap 08-subtle-drawer; $A shell input tap $((W-60)) 700; sleep 2
props 'wallpaper-colors = off'; reload; snap 09-off; drawer; snap 10-off-drawer; $A shell input tap $((W-60)) 700; sleep 2
props 'wallpaper-colors = banana'; reload; snap 11-invalid-is-bold; drawer; snap 11b-bold-again-drawer; $A shell input tap $((W-60)) 700; sleep 2
$A shell "printf 'background=#FFFFFF\nforeground=#111111\ncursor=#111111\n' > $H/.termux/colors.properties; chmod 644 $H/.termux/colors.properties"; reload; snap 12-light; drawer; snap 13-light-drawer; $A shell input tap $((W-60)) 700; sleep 2
$A shell rm $H/.termux/colors.properties; reload
pal 3F8F4A; open; snap 14-green
# latched CTRL
$A shell uiautomator dump /sdcard/u.xml; $A pull /sdcard/u.xml $O/u2.xml
B=$(python3 - $O/u2.xml <<'PY'
import re,sys
t=open(sys.argv[1]).read(); m=re.search(r'text="CTRL"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]',t); a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)
PY
); $A shell input tap $B; sleep 1; snap 15-ctrl
$A shell cmd uimode night yes; sleep 4; open; drawer; snap 16-night-drawer
$A logcat -d > $O/log.txt; grep -cE 'FATAL EXCEPTION' $O/log.txt; grep -A15 'FATAL EXCEPTION' $O/log.txt | head -60
exit 0
