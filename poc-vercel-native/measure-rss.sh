set -e
export LANG=C.UTF-8
export LC_ALL=C.UTF-8
cp /work/poc-vercel-native/bin/huang-mpp-parser /tmp/solo
chmod +x /tmp/solo
F1=(/mpp1/*.mpp)
F2=(/mpp2/*.mpp)

echo "=== PEAK RSS: MPP #1 (32 tasks) ==="
/usr/bin/time -v /tmp/solo "${F1[0]}" --stdout --strict-mpp >/dev/null 2>/tmp/time1.txt
grep -E "Elapsed|Maximum resident|User time|System time" /tmp/time1.txt

echo "=== PEAK RSS: MPP #2 (145 tasks) ==="
/usr/bin/time -v /tmp/solo "${F2[0]}" --stdout --strict-mpp >/dev/null 2>/tmp/time2.txt
grep -E "Elapsed|Maximum resident|User time|System time" /tmp/time2.txt

echo "=== STRIP SIZE COMPARISON ==="
cp /tmp/solo /tmp/solo_stripped
strip --strip-unneeded /tmp/solo_stripped
ls -lh /tmp/solo /tmp/solo_stripped
gzip -9 -c /tmp/solo > /tmp/solo.gz
gzip -9 -c /tmp/solo_stripped > /tmp/solo_stripped.gz
ls -lh /tmp/solo.gz /tmp/solo_stripped.gz
/tmp/solo_stripped "${F1[0]}" --stdout --strict-mpp >/dev/null && echo "STRIPPED BINARY RUNS OK!"