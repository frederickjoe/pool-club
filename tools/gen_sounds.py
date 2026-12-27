#!/usr/bin/env python3
"""生成 3D 桌球用到的全部程序化音效（16-bit PCM WAV，单声道 22050Hz）。

运行：
    python3 tools/gen_sounds.py
输出到 app/src/main/res/raw/：
    sfx_ball_hit.wav / sfx_cushion.wav / sfx_pocket.wav / sfx_cue_strike.wav
    sfx_win.wav / sfx_lose.wav / sfx_ui_click.wav
"""
import os
import wave
import numpy as np

RATE = 22050
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "raw")
rng = np.random.default_rng(20261227)


def t_axis(seconds):
    return np.arange(int(RATE * seconds)) / RATE


def exp_env(t, decay):
    return np.exp(-t * decay)


def noise(n):
    return rng.uniform(-1.0, 1.0, n)


def lowpass(x, alpha):
    """一阶低通，alpha 越小越闷。"""
    y = np.empty_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc += alpha * (v - acc)
        y[i] = acc
    return y


def highpass(x, alpha):
    return x - lowpass(x, alpha)


def sine(freq, t):
    return np.sin(2.0 * np.pi * freq * t)


def fade(x, ms=4.0):
    n = int(RATE * ms / 1000.0)
    if n * 2 >= len(x):
        return x
    ramp = np.linspace(0.0, 1.0, n)
    x[:n] *= ramp
    x[-n:] *= ramp[::-1]
    return x


def normalize(x, peak=0.88):
    m = np.max(np.abs(x))
    return x if m < 1e-9 else x * (peak / m)


def write_wav(name, samples):
    os.makedirs(OUT_DIR, exist_ok=True)
    samples = np.clip(samples, -1.0, 1.0)
    pcm = (samples * 32767.0).astype(np.int16)
    path = os.path.join(OUT_DIR, name)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(pcm.tobytes())
    print(f"{name}: {len(samples) / RATE:.3f}s, {os.path.getsize(path)} bytes")


def make_ball_hit():
    t = t_axis(0.10)
    body = (
        0.55 * sine(1860, t) * exp_env(t, 62)
        + 0.34 * sine(3170, t) * exp_env(t, 85)
        + 0.16 * sine(4700, t) * exp_env(t, 110)
        + 0.10 * sine(930, t) * exp_env(t, 48)
    )
    click = highpass(noise(len(t)), 0.55) * exp_env(t, 240) * 0.55
    return fade(normalize(body + click, 0.86), 2.0)


def make_cushion():
    t = t_axis(0.17)
    thud = (
        0.60 * sine(150, t) * exp_env(t, 34)
        + 0.28 * sine(228, t) * exp_env(t, 46)
        + 0.12 * sine(410, t) * exp_env(t, 70)
    )
    rub = lowpass(noise(len(t)), 0.08) * exp_env(t, 38) * 1.7
    click = sine(1250, t) * exp_env(t, 150) * 0.10
    return fade(normalize(thud + rub + click, 0.74), 4.0)


def make_pocket():
    t = t_axis(0.50)
    thump = (
        0.75 * sine(86, t) * exp_env(t, 9.0)
        + 0.35 * sine(128, t) * exp_env(t, 13.0)
        + 0.16 * sine(196, t) * exp_env(t, 19.0)
    )
    rumble = lowpass(noise(len(t)), 0.045) * exp_env(t, 10.5) * 2.6
    # 球在袋兜里滚动碰撞的细碎声
    rattle = np.zeros(len(t))
    for delay, amp, freq in ((0.035, 0.30, 520), (0.085, 0.20, 410), (0.15, 0.12, 330)):
        i0 = int(delay * RATE)
        seg_t = np.arange(len(t) - i0) / RATE
        rattle[i0:] += amp * sine(freq, seg_t) * np.exp(-seg_t * 42)
    return fade(normalize(thump + rumble + rattle, 0.82), 10.0)


def make_cue_strike():
    t = t_axis(0.085)
    knock = (
        0.65 * sine(430, t) * exp_env(t, 62)
        + 0.35 * sine(760, t) * exp_env(t, 95)
    )
    click = (
        0.55 * sine(2250, t) * exp_env(t, 170)
        + 0.32 * highpass(noise(len(t)), 0.6) * exp_env(t, 260)
    )
    return fade(normalize(knock + click, 0.82), 1.5)


def tone_seq(notes, total_seconds, peak=0.72):
    out = np.zeros(int(RATE * total_seconds))
    for start, dur, freq, amp in notes:
        i0 = int(start * RATE)
        n = min(int(dur * RATE), len(out) - i0)
        tt = np.arange(n) / RATE
        env = np.minimum(tt / 0.012, 1.0) * np.exp(-tt * 3.2)
        env[-min(n, int(0.03 * RATE)):] *= np.linspace(1.0, 0.0, min(n, int(0.03 * RATE)))
        wave_ = (
            sine(freq, tt) * 0.72
            + sine(freq * 2.0, tt) * 0.20
            + sine(freq * 3.01, tt) * 0.08
        )
        out[i0:i0 + n] += amp * env * wave_
    # 轻微大厅混响（错位叠加）
    wet = np.copy(out)
    for delay_ms, gain in ((85, 0.20), (170, 0.11), (290, 0.06)):
        shift = int(RATE * delay_ms / 1000.0)
        wet[shift:] += out[:-shift] * gain
    return normalize(wet, peak)


def make_win():
    notes = [
        (0.00, 0.42, 523.25, 0.50),
        (0.10, 0.42, 659.25, 0.48),
        (0.20, 0.42, 783.99, 0.48),
        (0.32, 0.62, 1046.50, 0.56),
        (0.48, 0.85, 1318.51, 0.34),
    ]
    return fade(tone_seq(notes, 1.55, 0.76), 8.0)


def make_lose():
    notes = [
        (0.00, 0.50, 440.00, 0.48),
        (0.17, 0.50, 349.23, 0.46),
        (0.34, 0.55, 293.66, 0.46),
        (0.54, 0.95, 220.00, 0.50),
    ]
    return fade(tone_seq(notes, 1.60, 0.68), 10.0)


def make_ui_click():
    t = t_axis(0.045)
    x = (
        0.6 * sine(980, t) * exp_env(t, 120)
        + 0.3 * sine(1700, t) * exp_env(t, 170)
        + 0.18 * highpass(noise(len(t)), 0.6) * exp_env(t, 260)
    )
    return fade(normalize(x, 0.6), 1.5)


def main():
    write_wav("sfx_ball_hit.wav", make_ball_hit())
    write_wav("sfx_cushion.wav", make_cushion())
    write_wav("sfx_pocket.wav", make_pocket())
    write_wav("sfx_cue_strike.wav", make_cue_strike())
    write_wav("sfx_win.wav", make_win())
    write_wav("sfx_lose.wav", make_lose())
    write_wav("sfx_ui_click.wav", make_ui_click())


if __name__ == "__main__":
    main()
