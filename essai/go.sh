timeout -k 10 2700 python3 -u essai/e2e7.py > /tmp/journal.txt 2>&1 < /dev/null
pkill -f "wait-for-device logcat"; pkill -f "adb logcat"; pkill -f "adb wait-for"; pkill -f screenrecord
timeout 20 adb logcat -d -s AndroidRuntime:E | tail -60 >> /tmp/journal.txt
cp /tmp/journal.txt essai/journal.txt
true
