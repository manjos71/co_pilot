#!/bin/bash
# Reconecta celular e tablet por Wi-Fi (depuração sem fio).
#
# Causa do "o tablet reconhece o PC mas não conecta": o /usr/bin/adb do Debian (v34) falha no aperto de mão TLS com
# o Android 12 do tablet ("Handshake failed ... invalid library"). O adb do SDK (platform-tools) conecta.
# O tablet também não anuncia a porta de conexão na rede (mDNS), então a extensão do QR pareia mas não acha a porta.
#
# Uso:
#   ./adb-reconnect.sh                    # reinicia o adb do SDK e conecta o que encontrar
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

# Aparelho pelo USB: descobre o IP e a porta da depuração sem fio dele
for s in $("$ADB" devices | awk 'NR>1 && $2=="device" && $1 !~ /:|_adb-tls/ {print $1}'); do
    ip=$("$ADB" -s "$s" shell ip -4 addr show wlan0 2>/dev/null | awk '/inet /{sub(/\/.*/,"",$2); print $2}')
    [ -z "$ip" ] && continue
    for hex in $("$ADB" -s "$s" shell "cat /proc/net/tcp6 /proc/net/tcp" 2>/dev/null | awk 'NR>1 && $4=="0A"{split($2,a,":"); print a[2]}' | sort -u); do
        port=$((16#$hex))
        [ "$port" -lt 30000 ] && continue   # portas da depuração sem fio são altas (37000–44000 etc.)
        "$ADB" connect "$ip:$port" 2>&1 | grep -q "connected to" && echo "USB $s → Wi-Fi $ip:$port conectado" && break
    done
done

# IP:porta passado na linha de comando
[ -n "$1" ] && "$ADB" connect "$1"

# Aparelhos que anunciam a porta na rede (o celular)
sleep 2
"$ADB" mdns services | awk 'NR>1 && $2 ~ /tls-connect/ {print $3}' | while read -r addr; do "$ADB" connect "$addr" >/dev/null; done

sleep 1
echo ""
"$ADB" devices -l
