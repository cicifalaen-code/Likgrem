#!/bin/sh
# Jalankan di VPS: sudo sh pasang.sh
set -e
mkdir -p /opt/likgram
cp "$(dirname "$0")/likgram_server.py" /opt/likgram/
if [ ! -f /opt/likgram/env ]; then
printf 'Tempel token bot dari @BotFather (tidak ditampilkan): '
stty -echo; read -r TOKEN; stty echo; echo
( umask 077; printf 'BOT_TOKEN=%s\n' "$TOKEN" > /opt/likgram/env )
fi
cat > /etc/systemd/system/likgram.service <<'UNIT'
[Unit]
Description=Likgram server
After=network-online.target

[Service]
EnvironmentFile=/opt/likgram/env
Environment=DB_PATH=/var/lib/likgram/likgram.db
ExecStart=/usr/bin/python3 /opt/likgram/likgram_server.py
DynamicUser=yes
StateDirectory=likgram
Restart=always

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable likgram
systemctl restart likgram
sleep 2
curl -s http://127.0.0.1:8790/health; echo
