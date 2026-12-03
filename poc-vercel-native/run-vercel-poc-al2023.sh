set -e
export LANG=C.UTF-8
export LC_ALL=C.UTF-8
dnf install -y -q nodejs20 >/dev/null
echo "Node version inside AL2023: $(node -v)"
which java 2>&1 || echo "Confirmed: NO Java/JDK installed"
chmod +x /work/poc-vercel-native/vercel-app/bin/huang-mpp-parser
cd /work/poc-vercel-native/vercel-app
F1=(/mpp1/*.mpp)
F2=(/mpp2/*.mpp)
node test-poc.mjs --mpp1 "${F1[0]}" --mpp2 "${F2[0]}" --mpp-pwd /pwdtest/dummy-locked.mpp --mpp-pwd-secret HuangTest123