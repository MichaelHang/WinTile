#!/bin/bash
cd "$(dirname "$0")"

# 安装依赖
if [ ! -d "node_modules" ]; then
    echo "安装依赖..."
    npm install
fi

# 运行服务器
npx tsx src/index.ts
