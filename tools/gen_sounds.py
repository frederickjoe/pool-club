#!/usr/bin/env python3
"""生成 3D 桌球用到的全部程序化音效（16-bit PCM WAV，单声道 44100Hz）。

运行：
    python3 tools/gen_sounds.py
输出到 app/src/main/res/raw/：
    sfx_ball_hit.wav / sfx_cushion.wav / sfx_pocket.wav / sfx_cue_strike.wav
    sfx_win.wav / sfx_lose.wav / sfx_ui_click.wav

音色设计（尽量接近真实球房）：
- 球碰球：酚醛树脂球的清脆高频“咔嗒”声，短促冲击噪声 + 多个非谐高 Q 模态 + 轻微低频实体感。
- 撞库：橡胶库边与木质轨道的闷实“砰”声，中低频为主、高频仅作为轻微接触感。
- 落袋：球撞袋口衬垫/黑洞、落入塑料回球道的空洞闷响，随后是回球道里滚动和几次渐弱的碰撞。
- 球杆击球：皮头撞球的“啪/笃”声，比球碰球更软、更短，带明显中低频木杆感。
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


def make_ball_hit():
    """酚醛树脂球碰撞：清脆但带实体/共鸣的“咔嗒”，不是干薄的高频敲击。

    关键：宽带瞬态只占小部分，主体由 520~10100Hz 的密集非谐模态群构成，
    低中频提供球体厚度、中高频提供清脆感，衰减比木块敲击更长且带轻微球房反射。
    """
    dur = 0.34
    t = t_axis(dur)
    out = np.zeros_like(t)

    # 接触瞬态：比主体弱，避免只剩噪声“沙”的一声
    out += 0.34 * noise_burst(dur, 1500, 9500, 220, 0.00012)
    out += 0.10 * noise_burst(dur, 550, 3600, 150, 0.00020)

    # 密集非谐模态群：低中频实体 + 1.3~5kHz 清脆主体 + 轻微高频空气感
    modes = (
        (520.0, 0.035, 42.0),
        (760.0, 0.050, 48.0),
        (1040.0, 0.080, 54.0),
        (1320.0, 0.155, 62.0),
        (1650.0, 0.225, 68.0),
        (2010.0, 0.290, 74.0),
        (2420.0, 0.345, 80.0),
        (2880.0, 0.365, 88.0),
        (3380.0, 0.340, 96.0),
        (3940.0, 0.295, 106.0),
        (4560.0, 0.250, 118.0),
        (5260.0, 0.205, 130.0),
        (6040.0, 0.160, 144.0),
        (6900.0, 0.120, 160.0),
        (7860.0, 0.085, 176.0),
        (8920.0, 0.055, 194.0),
        (10100.0, 0.032, 214.0),
    )
    for freq, amp, decay in modes:
        # 酚醛球碰撞不是瞬时木块声：模态衰减稍慢一些，保留真实球体的余韵
        out += modal(t, freq, decay * 0.72, amp, rise=0.00016, detune=0.012)
    out = add_early_reflections(out, tail_s=0.09, taps=((9, 0.10), (17, 0.065), (27, 0.043), (41, 0.026), (58, 0.015)))
    return fade(normalize(out, 0.88), 1.5)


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


def make_pocket():
    """落袋：袋口衬垫轻碰 → 袋兜/回球道空腔闷响 → 回球道里几次清脆弹跳 → 短尾音。"""
    dur = 0.72
    out = np.zeros(int(RATE * dur))

    # 1) 球刚越过袋口、轻碰袋口衬垫
    add_event(
        out, 0.000, 0.14,
        modes=((420.0, 0.22, 50.0), (660.0, 0.25, 60.0), (980.0, 0.20, 78.0), (1420.0, 0.12, 100.0)),
        noises=((350, 4500, 0.20, 110, 0.00030),),
    )
    # 2) 球落入袋兜/回球道的主闷响：空腔中频为主 + 一点低频厚度
    add_event(
        out, 0.055, 0.30,
        modes=(
            (185.0, 0.100, 26.0), (285.0, 0.180, 32.0), (430.0, 0.240, 38.0),
            (600.0, 0.280, 44.0), (810.0, 0.300, 52.0), (1080.0, 0.280, 62.0),
            (1400.0, 0.240, 74.0), (1800.0, 0.190, 88.0), (2300.0, 0.130, 104.0),
            (2900.0, 0.080, 122.0),
        ),
        noises=(
            (350, 3800, 0.38, 85, 0.00030),
            (1400, 6200, 0.24, 170, 0.00018),
            (3000, 9000, 0.100, 260, 0.00012),
        ),
    )
    # 3) 回球道里清脆的渐弱弹跳碰撞
    rattle = (
        (0.145, 0.22, (560.0, 860.0, 1280.0, 1750.0), 6200, 0.36),
        (0.215, 0.18, (500.0, 760.0, 1120.0, 1600.0), 5600, 0.32),
        (0.295, 0.14, (620.0, 940.0, 1350.0), 5000, 0.30),
        (0.385, 0.10, (480.0, 700.0, 1040.0), 4200, 0.27),
        (0.490, 0.065, (540.0, 800.0), 3600, 0.24),
    )
    for delay, amp, freqs, hi, decay in rattle:
        modes = tuple((f * rng.uniform(0.95, 1.05), amp * (0.85 / (i + 1)), decay * rng.uniform(0.86, 1.14)) for i, f in enumerate(freqs))
        add_event(
            out, delay, 0.20,
            modes=modes,
            noises=((450, hi, amp * 0.45, decay * 1.6, 0.00022),),
        )
    # 4) 回球道滚动尾音：很轻的沙沙声，不做轰鸣
    t = t_axis(dur)
    roll = fft_band(rng.standard_normal(len(t)), 160, 900, 4)
    env = np.clip((t - 0.10) / 0.06, 0.0, 1.0) * exp_env(np.maximum(t - 0.12, 0.0), 12.0)
    env *= 0.82 + 0.18 * np.sin(2.0 * np.pi * 8.5 * t)
    roll = roll / (np.max(np.abs(roll)) + 1e-9) * env
    out += 0.032 * roll

    out = add_early_reflections(out, tail_s=0.075, taps=((10, 0.075), (19, 0.05), (31, 0.03), (47, 0.018)))
    return fade(normalize(out, 0.84), 16.0)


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
    write_wav("sfx_ball_hit.wav", make_ball_hit())
    write_wav("sfx_cushion.wav", make_cushion())
    write_wav("sfx_pocket.wav", make_pocket())
    write_wav("sfx_cue_strike.wav", make_cue_strike())
    write_wav("sfx_win.wav", make_win())
    write_wav("sfx_lose.wav", make_lose())
    write_wav("sfx_ui_click.wav", make_ui_click())


if __name__ == "__main__":
    main()
