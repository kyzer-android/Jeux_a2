timeout 3300 python3 -u essai/e2e7.py > essai/journal.txt 2>&1
adb logcat -d -s AndroidRuntime:E | tail -60 >> essai/journal.txt
true
