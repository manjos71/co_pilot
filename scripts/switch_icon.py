#!/usr/bin/env python3
"""
Troca o ícone do aplicativo Co-Pilot.
Uso:
  python3 scripts/switch_icon.py shield   (Opção A: Escudo Guardião & Radar)
  python3 scripts/switch_icon.py avatar   (Opção B: Avatar / Capacete Co-Piloto)
  python3 scripts/switch_icon.py /caminho/para/imagem.jpg
"""
import sys
import os
import gi
gi.require_version('GdkPixbuf', '2.0')
from gi.repository import GdkPixbuf

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES_DIR = os.path.join(BASE_DIR, 'android/app/src/main/res')

PRESETS = {
    'confianca': os.path.join(RES_DIR, 'icon_decisao_confianca_neon.jpg'),
    'decisao': os.path.join(RES_DIR, 'icon_decisao_confianca_neon.jpg'),
    'conselheiro': os.path.join(RES_DIR, 'icon_conselheiro_assistente_neon.jpg'),
    'assistente': os.path.join(RES_DIR, 'icon_conselheiro_assistente_neon.jpg'),
    'escolha': os.path.join(RES_DIR, 'icon_escolha_inteligente_neon.jpg'),
    'inteligente': os.path.join(RES_DIR, 'icon_escolha_inteligente_neon.jpg'),
    'shield': os.path.join(RES_DIR, 'icon_shield_radar.jpg'),
    'avatar': os.path.join(RES_DIR, 'icon_avatar_visor.jpg'),
}

target = sys.argv[1] if len(sys.argv) > 1 else 'confianca'
src_path = PRESETS.get(target.lower(), target)

if not os.path.exists(src_path):
    print(f"Erro: Arquivo não encontrado: {src_path}")
    print("Opções disponíveis: 'confianca', 'conselheiro', 'escolha', 'shield', 'avatar'")
    sys.exit(1)

pix = GdkPixbuf.Pixbuf.new_from_file(src_path)
sizes = {
    os.path.join(RES_DIR, 'mipmap-mdpi/ic_launcher.png'): (48, 48),
    os.path.join(RES_DIR, 'mipmap-hdpi/ic_launcher.png'): (72, 72),
    os.path.join(RES_DIR, 'mipmap-xhdpi/ic_launcher.png'): (96, 96),
    os.path.join(RES_DIR, 'mipmap-xxhdpi/ic_launcher.png'): (144, 144),
    os.path.join(RES_DIR, 'mipmap-xxxhdpi/ic_launcher.png'): (192, 192),
}

for path, (w, h) in sizes.items():
    scaled = pix.scale_simple(w, h, GdkPixbuf.InterpType.BILINEAR)
    scaled.savev(path, 'png', [], [])
    print(f"Atualizado: {os.path.relpath(path, BASE_DIR)} ({w}x{h})")

print(f"\nÍcone '{target}' aplicado com sucesso no aplicativo!")

