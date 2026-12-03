set -e
export LANG=C.UTF-8
export LC_ALL=C.UTF-8
rm -rf /work/poc-vercel-native/native-config/*
java -version
native-image --version

echo "=== TRACE 1: MPP #1 (with timephased) ==="
F1=$(find /mpp1 -maxdepth 1 -name "*.mpp" | head -n 1)
java -agentlib:native-image-agent=config-output-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar "$F1" --stdout --strict-mpp --display-name "sample1.mpp" > /tmp/t1.json
echo "Trace 1 JSON bytes: $(wc -c < /tmp/t1.json)"

echo "=== TRACE 2: MPP #1 (without timephased) ==="
java -agentlib:native-image-agent=config-merge-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar "$F1" --stdout --strict-mpp --no-timephased --display-name "sample1.mpp" > /tmp/t1_notp.json

echo "=== TRACE 3: MPP #2 (145 tasks, 7 WBS levels, baseline) ==="
F2=$(find /mpp2 -maxdepth 1 -name "*.mpp" | head -n 1)
java -agentlib:native-image-agent=config-merge-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar "$F2" --stdout --strict-mpp --display-name "sample2.mpp" > /tmp/t2.json
echo "Trace 3 JSON bytes: $(wc -c < /tmp/t2.json)"

echo "=== TRACE 4: Error paths (fake XML, missing file, help) ==="
echo '<?xml version="1.0"?><Project/>' > /tmp/fake.mpp
java -agentlib:native-image-agent=config-merge-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar /tmp/fake.mpp --stdout --strict-mpp > /tmp/err1.json || true
java -agentlib:native-image-agent=config-merge-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar /tmp/does_not_exist.mpp --stdout > /tmp/err2.json || true
java -agentlib:native-image-agent=config-merge-dir=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar --help > /dev/null || true

echo "=== GENERATED NATIVE CONFIG FILES ==="
ls -lh /work/poc-vercel-native/native-config/