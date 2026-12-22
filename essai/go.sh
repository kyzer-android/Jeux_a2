python3 essai/e2e.py > essai/journal.txt 2>&1
adb logcat -d -s AndroidRuntime:E | tail -40 >> essai/journal.txt
true
