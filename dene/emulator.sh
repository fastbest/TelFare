#!/bin/bash
# Emülatörde TelFare'ı sahte bir laptopa bağlar, ekran görüntüsü alır.
mkdir -p goruntu; PK=uz.fastbest.telfare
python3 -u dene/sahte_pc.py > goruntu/komutlar.txt 2>&1 &
cek() { adb exec-out screencap -p > goruntu/$1.png; echo "== $1" >> goruntu/komutlar.txt; }
dugme() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > goruntu/u.xml; python3 - "$1" <<'P'
import re,sys
s=open('goruntu/u.xml',encoding='utf-8').read()
m=re.search(r'content-desc="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%re.escape(sys.argv[1]),s)
print(*( [(int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2] if m else [1,1]))
P
}
adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r app/build/outputs/apk/debug/app-debug.apk
for i in BLUETOOTH_CONNECT BLUETOOTH_ADVERTISE; do adb shell pm grant $PK android.permission.$i || true; done
echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="ip">10.0.2.2</string><string name="ad">Oprekin-PC</string><string name="dil">tr</string></map>' > /tmp/telfare.xml
adb push /tmp/telfare.xml /data/local/tmp/telfare.xml; adb shell chmod 644 /data/local/tmp/telfare.xml
adb shell run-as $PK mkdir -p shared_prefs; adb shell run-as $PK cp /data/local/tmp/telfare.xml shared_prefs/telfare.xml
adb shell am start -W -n $PK/.MainActivity; sleep 6; cek 1-acilis
adb shell input tap $(dugme "Laptop ekranı"); sleep 1; cek 2-bekle; sleep 5; cek 3-dik
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
adb emu sensor set acceleration 9.8:0:0; sleep 5; cek 4-yan
set -- 1140 540
adb shell input tap 40 540; sleep 1; echo "-- siyah bosluga dokunuldu (beklenen: hicbir sey)" >> goruntu/komutlar.txt
adb shell input tap $1 $2; sleep 1; echo "-- ortaya dokunuldu (beklenen 683 384)" >> goruntu/komutlar.txt
adb shell input swipe $1 $2 $1 $(($2-200)) 400; sleep 1; echo "-- yukari kaydirildi (beklenen W -1)" >> goruntu/komutlar.txt
adb shell input swipe $1 $2 $1 $2 900; sleep 1; echo "-- basili tutuldu (beklenen C 2)" >> goruntu/komutlar.txt
adb shell input tap $1 $2; adb shell input tap $1 $2; sleep 1; echo "-- cift dokunuldu" >> goruntu/komutlar.txt
adb shell input tap $(dugme "Klavye"); sleep 3; cek 5-klavye; adb shell input text "merhaba"; sleep 1; cek 6-yazi
adb shell input keyevent 4; sleep 2; adb shell input tap $(dugme "Klavye"); sleep 2; cek 7-klavye-kapali
adb emu sensor set acceleration 0:9.8:0; sleep 4; cek 8-dik-tekrar
adb shell input keyevent 3; sleep 2; adb shell am start -n $PK/.MainActivity; sleep 5; cek 9-geri-donus
adb shell input tap $(dugme "Laptop ekranı"); sleep 1; adb shell input tap $(dugme "Laptop ekranı"); sleep 1; cek 10-son
adb logcat -d | grep -E "AndroidRuntime|FATAL|telfare" | tail -60 > goruntu/hata.txt
adb shell pidof $PK > goruntu/pid.txt || echo "UYGULAMA KAPANMIS" > goruntu/pid.txt
rm -f goruntu/u.xml; true
