#!/bin/bash
# Reconecta celular e tablet por Wi-Fi (depuração sem fio).
#
# Causa do "o tablet reconhece o PC mas não conecta": o /usr/bin/adb do Debian (v34) falha no aperto de mão TLS com
# o Android 12 do tablet ("Handshake failed ... invalid library"). O adb do SDK (platform-tools) conecta.
# O tablet também não anuncia a porta de conexão na rede (mDNS), então a extensão do QR pareia mas não acha a porta.
#
# Uso:
#   ./adb-reconnect.sh                    # reinicia o adb do SDK e conecta o que encontrar
#   Sempre que o tablet voltar pelo USB (perdeu o Wi-Fi), rode sem argumentos: ele deixa o Wi-Fi pronto.
#   ./adb-reconnect.sh 192.168.15.103:34123   # conecta este IP:porta (veja em Depuração sem fio no tablet)

ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
[ -x "$ADB" ] || { echo "adb do SDK não encontrado em $ADB"; exit 1; }
echo "Usando $("$ADB" version | sed -n 2p) ($ADB)"

# Servidor do adb velho (Debian) não conecta o tablet: troca pelo do SDK. Se já é o do SDK, NÃO reinicia — o Android
# Studio derruba servidores que ele não iniciou e as conexões feitas por IP caem junto.
srv=$(pgrep -f "adb.*fork-server" | head -1)
if [ -n "$srv" ] && [ "$(readlink -f /proc/$srv/exe)" != "$(readlink -f "$ADB")" ]; then
    echo "Servidor adb antigo ($(readlink -f /proc/$srv/exe)): trocando pelo do SDK"
    "$ADB" kill-server 2>/dev/null
    sleep 1
fi
"$ADB" start-server

# Aparelho pelo USB: deixa a depuração sem fio pronta para a próxima vez (descobre o IP e a porta e conecta).
# 1) porta da depuração sem fio já aberta → conecta nela;
# 2) senão liga a depuração sem fio pelo USB (settings) e procura de novo;
# 3) senão abre a porta 5555 (adb tcpip) — vale até o aparelho reiniciar.
wifi_ports() { "$ADB" -s "$1" shell "cat /proc/net/tcp6 /proc/net/tcp" 2>/dev/null |
    awk 'NR>1 && $4=="0A"{split($2,a,":"); print a[2]}' | sort -u | while read -r hex; do
        port=$((16#$hex)); [ "$port" -ge 30000 ] && echo "$port"   # portas da depuração sem fio são altas (37000–44000 etc.)
    done; }
try_connect() {  # $1=serial $2=ip
    for port in $(wifi_ports "$1"); do
        "$ADB" connect "$2:$port" 2>&1 | grep -q "connected to" && echo "USB $1 → Wi-Fi $2:$port conectado" && return 0
    done
    return 1
}
for s in $("$ADB" devices | awk 'NR>1 && $2=="device" && $1 !~ /:|_adb-tls/ {print $1}'); do
    ip=$("$ADB" -s "$s" shell ip -4 addr show wlan0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2); print $2}')
    [ -z "$ip" ] && continue
    try_connect "$s" "$ip" && continue
    echo "USB $s: depuração sem fio desligada — ligando pelo USB"
    "$ADB" -s "$s" shell settings put global adb_wifi_enabled 1 2>/dev/null
    sleep 3
    try_connect "$s" "$ip" && continue
    echo "USB $s: abrindo a porta 5555 (vale até reiniciar o aparelho)"
    "$ADB" -s "$s" tcpip 5555 >/dev/null 2>&1
    sleep 2
    "$ADB" connect "$ip:5555" 2>&1 | grep -q "connected to" && echo "USB $s → Wi-Fi $ip:5555 conectado" \
        || echo "USB $s: não consegui conectar por Wi-Fi ($ip)"
done

# IP:porta passado na linha de comando
[ -n "$1" ] && "$ADB" connect "$1"

# Aparelhos que anunciam a porta na rede (o celular)
sleep 2
"$ADB" mdns services | awk 'NR>1 && $2 ~ /tls-connect/ {print $3}' | while read -r addr; do "$ADB" connect "$addr" >/dev/null; done

sleep 1
echo ""
"$ADB" devices -l
