#!/bin/zsh
# 生成一页使用说明：tools/使用说明.html -> 使用说明.pdf
cd "${0:A:h}/.." || exit 1
T=$(mktemp -d)
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless --no-pdf-header-footer --allow-file-access-from-files \
  --virtual-time-budget=6000 --user-data-dir=$T --print-to-pdf=使用说明.pdf "file://$PWD/tools/使用说明.html" 2>/dev/null
rm -rf $T; ls -l 使用说明.pdf
