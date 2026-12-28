#!/usr/bin/env python3
"""生成 3D 桌球用到的程序化音效（16-bit PCM WAV，单声道 44100Hz）。

运行：
    python3 tools/gen_sounds.py
输出到 app/src/main/res/raw/：
    sfx_cushion.wav / sfx_cue_strike.wav / sfx_win.wav / sfx_lose.wav / sfx_ui_click.wav

说明：
- sfx_ball_hit.wav 不使用本脚本生成，而是使用 CC0 真实录音
  “billiard ball clack” by Za-Games（Freesound #539854，CC0 1.0），
  来源：https://freesound.org/people/Za-Games/sounds/539854/
- 落袋音效已按要求移除（PoolViewModel 不再播放 POCKET 声音，res/raw 不包含 sfx_pocket.wav）。
- 撞库：橡胶库边 + 木质轨道的中低频“砰”声。
- 球杆击球：皮头撞球较柔和的“啪/笃”声。
"""
import os
import wave
import numpy as np

RATE = 44100
OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "raw")
rng = np.random.default_rng(20261227)


def t_axis(seconds):
    return np.arange(int(RATE * seconds)) / RATE


def exp_env(t, decay):
    return np.exp(-t * decay)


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


def fft_band(x, lo, hi, slope=4):
    """零相位平滑带通（FFT 域 Butterworth 近似），用于塑造冲击噪声的频谱。"""
    n = len(x)
    if n < 4:
        return x
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(n, 1.0 / RATE)
    f_safe = np.maximum(f, 1e-3)
    hp = 1.0 / (1.0 + (lo / f_safe) ** slope)
    lp = 1.0 / (1.0 + (f / hi) ** slope)
    return np.fft.irfft(spec * hp * lp, n)


def noise_burst(length_s, lo, hi, decay, attack=0.00025, slope=4):
    """带通噪声冲击：极快起音 + 指数衰减，峰值归一化到 1。"""
    t = t_axis(length_s)
    n = rng.standard_normal(len(t))
    y = fft_band(n, lo, hi, slope)
    env = (1.0 - np.exp(-t / max(attack, 1e-5))) * exp_env(t, decay)
    y *= env
    m = np.max(np.abs(y))
    return y if m < 1e-9 else y / m


def modal(t, freq, decay, amp, rise=0.00018, detune=0.011, phase=None):
    """指数衰减的实心球/木质模态：主峰 + 轻微失谐副峰，避免纯正弦的电子感。"""
    if phase is None:
        phase = rng.uniform(0.0, 2.0 * np.pi)
    env = (1.0 - np.exp(-t / rise)) * exp_env(t, decay)
    w = 0.64 * np.sin(2.0 * np.pi * freq * t + phase)
    w += 0.36 * np.sin(2.0 * np.pi * freq * (1.0 + detune) * t + phase * 1.7 + 0.7)
    return amp * env * w


def add_event(out, start_s, dur_s, modes=(), noises=()):
    """把一段由多个模态 + 带通噪声组成的事件叠加到 out 的 start_s 处。"""
    i0 = int(start_s * RATE)
    n = min(int(dur_s * RATE), len(out) - i0)
    if n <= 0:
        return
    t = np.arange(n) / RATE
    ev = np.zeros(n)
    for freq, amp, decay in modes:
        ev += modal(t, freq, decay, amp)
    for lo, hi, amp, decay, attack in noises:
        nb = noise_burst(dur_s, lo, hi, decay, attack)[:n]
        ev += amp * nb
    out[i0:i0 + n] += ev


def add_early_reflections(x, tail_s=0.075, taps=((7, 0.10), (13, 0.07), (21, 0.048), (33, 0.032), (47, 0.020))):
    """加入很短的球房早期反射，给干涩的直达声一点空间感与厚度。"""
    extra = int(RATE * tail_s)
    out = np.concatenate([x, np.zeros(extra)])
    for ms, gain in taps:
        shift = int(RATE * ms / 1000.0)
        if shift + len(x) <= len(out):
            out[shift:shift + len(x)] += x * gain
    return out


def make_cushion():
    """橡胶库边 + 木质轨道：有弹性冲击感的“砰/笃”，低中频厚实但不闷成低音炮。"""
    dur = 0.34
    t = t_axis(dur)
    out = np.zeros_like(t)

    # 橡胶压陷瞬态：中频为主，带一点表面摩擦“扑”
    out += 0.27 * noise_burst(dur, 280, 2400, 62, 0.00027)
    out += 0.18 * noise_burst(dur, 700, 4300, 138, 0.00017)
    out += 0.080 * noise_burst(dur, 2400, 7200, 260, 0.00014)

    # 模态群：保留低中频厚度，同时强化 800~2500Hz 的木质轨道箱体共鸣
    modes = (
        (150.0, 0.060, 24.0),
        (235.0, 0.130, 28.0),
        (330.0, 0.230, 32.0),
        (455.0, 0.300, 37.0),
        (610.0, 0.330, 43.0),
        (790.0, 0.320, 50.0),
        (995.0, 0.300, 58.0),
        (1230.0, 0.260, 68.0),
        (1500.0, 0.210, 80.0),
        (1810.0, 0.160, 94.0),
        (2170.0, 0.115, 110.0),
        (2600.0, 0.080, 126.0),
        (3100.0, 0.050, 145.0),
    )
    for freq, amp, decay in modes:
        out += modal(t, freq, decay, amp, rise=0.00028, detune=0.016)
    out = add_early_reflections(out, tail_s=0.075, taps=((9, 0.075), (16, 0.052), (27, 0.036), (42, 0.022)))
    return fade(normalize(out, 0.82), 2.5)


def make_cue_strike():
    """皮头击球：比球碰球软一档的“啪/笃”，中高频清楚但不干硬。"""
    dur = 0.16
    t = t_axis(dur)
    out = np.zeros_like(t)

    out += 0.32 * noise_burst(dur, 900, 5500, 235, 0.00015)
    out += 0.085 * noise_burst(dur, 250, 1500, 110, 0.00025)
    modes = (
        (360.0, 0.125, 60.0),
        (560.0, 0.185, 70.0),
        (820.0, 0.235, 80.0),
        (1120.0, 0.250, 90.0),
        (1480.0, 0.220, 102.0),
        (1900.0, 0.170, 116.0),
        (2400.0, 0.130, 132.0),
        (3000.0, 0.095, 150.0),
        (3700.0, 0.065, 172.0),
    )
    for freq, amp, decay in modes:
        out += modal(t, freq, decay, amp, rise=0.00018, detune=0.013)
    out = add_early_reflections(out, tail_s=0.06, taps=((7, 0.075), (14, 0.05), (24, 0.03)))
    return fade(normalize(out, 0.84), 1.2)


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
    wet = np.copy(out)
    for delay_ms, gain in ((85, 0.20), (170, 0.11), (290, 0.06)):
        shift = int(RATE * delay_ms / 1000.0)
        wet[shift:] += out[:-shift] * gain
    return normalize(wet, peak)


def sine(freq, t):
    return np.sin(2.0 * np.pi * freq * t)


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
        + 0.18 * (noise_burst(0.045, 1800, 8000, 260, 0.0001))[:len(t)]
    )
    return fade(normalize(x, 0.6), 1.5)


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


def main():
    write_wav("sfx_cushion.wav", make_cushion())
    write_wav("sfx_cue_strike.wav", make_cue_strike())
    write_wav("sfx_win.wav", make_win())
    write_wav("sfx_lose.wav", make_lose())
    write_wav("sfx_ui_click.wav", make_ui_click())


if __name__ == "__main__":
    main()
