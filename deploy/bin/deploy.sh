#!/bin/bash

# 本脚本的作用是停止当前Spring Boot应用，然后再次部署
PID=$(ps -ef | grep litemall.jar | grep -v grep | awk '{ print $2 }')

if [ ! -z "$PID" ]
then
    kill $PID
    # 应用已启用优雅停机：SIGTERM 后等待在途请求与异步任务收尾（最长约 120 秒），
    # 期间端口仍被占用。必须等旧进程完全退出再启动新进程，否则新进程绑定端口失败。
    # 超时不强杀（强杀会丢失在途请求），中止部署交由人工核查。
    for i in $(seq 1 120)
    do
        if ! kill -0 $PID 2>/dev/null
        then
            break
        fi
        sleep 1
    done
    if kill -0 $PID 2>/dev/null
    then
        echo "旧进程 $PID 超过 120 秒仍未退出，中止部署，请人工核查" >&2
        exit 1
    fi
fi

cd /home/ubuntu/deploy/litemall || exit 2
nohup java -jar litemall.jar > log.log 2>&1 &