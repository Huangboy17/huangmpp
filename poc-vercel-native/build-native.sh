set -e
export LANG=C.UTF-8
export LC_ALL=C.UTF-8
rm -rf /work/poc-vercel-native/bin/*
mkdir -p /work/poc-vercel-native/bin

echo "=== STARTING GRAALVM NATIVE IMAGE BUILD (Linux x86_64, AL2023, -march=compatibility) ==="
native-image \
  --no-fallback \
  -O2 \
  -march=compatibility \
  -H:+AddAllCharsets \
  -H:ConfigurationFileDirectories=/work/poc-vercel-native/native-config \
  -jar /work/target/HuangMPPParser.jar \
  -o /work/poc-vercel-native/bin/huang-mpp-parser

echo "=== BINARY ARTIFACTS ==="
ls -lh /work/poc-vercel-native/bin/
file /work/poc-vercel-native/bin/huang-mpp-parser
ldd /work/poc-vercel-native/bin/huang-mpp-parser
gzip -9 -c /work/poc-vercel-native/bin/huang-mpp-parser > /tmp/huang-mpp-parser.gz
echo "=== GZIPPED SIZE ==="
ls -lh /tmp/huang-mpp-parser.gz