#!/usr/bin/env bash
set -eu
ffmpeg -nostdin -y -loglevel error -f lavfi -i color=c=0x0c2233:s=1280x720:r=30 -vf "drawtext=fontfile=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf:text='Xin chào Việt Nam':fontcolor=white:fontsize=54:x=(w-tw)/2:y=560" -frames:v 1 -c:v libx264 -profile:v baseline -pix_fmt yuv420p -tune zerolatency -f h264 sample.h264
