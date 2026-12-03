set -e
export LANG=C.UTF-8
export LC_ALL=C.UTF-8

mkdir -p /tmp/solo
cp /work/poc-vercel-native/bin/huang-mpp-parser /tmp/solo/huang-mpp-parser
chmod +x /tmp/solo/huang-mpp-parser

F1=(/mpp1/*.mpp)
F2=(/mpp2/*.mpp)

echo "=== RUN #1: REAL MPP #1 - SOLO BINARY IN CLEAN AL2023 ==="
START_MS=$(date +%s%3N)
/tmp/solo/huang-mpp-parser "${F1[0]}" --stdout --strict-mpp --display-name "sample1.mpp" > /work/poc-vercel-native/native-out-1.json
END_MS=$(date +%s%3N)
echo "MPP #1 Exit=$? Elapsed=$((END_MS - START_MS))ms JSON=$(wc -c < /work/poc-vercel-native/native-out-1.json) bytes"

echo "=== RUN #2: REAL MPP #2 - SOLO BINARY IN CLEAN AL2023 ==="
START_MS=$(date +%s%3N)
/tmp/solo/huang-mpp-parser "${F2[0]}" --stdout --strict-mpp --display-name "sample2.mpp" > /work/poc-vercel-native/native-out-2.json
END_MS=$(date +%s%3N)
echo "MPP #2 Exit=$? Elapsed=$((END_MS - START_MS))ms JSON=$(wc -c < /work/poc-vercel-native/native-out-2.json) bytes"