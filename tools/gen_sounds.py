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
    dur = 0.22
    t = t_axis(dur)
    out = np.zeros_like(t)

    # 1) 极短的宽带“咔”冲击：酚醛球接触瞬间的高频能量
    out += 0.62 * noise_burst(dur, 2200, 11500, 115, 0.00010)
    out += 0.20 * noise_burst(dur, 800, 4200, 190, 0.00016)

    # 2) 酚醛树脂球的非谐模态群：2~10kHz 为主，衰减很快
    modes = (
        (720.0, 0.055, 125.0),
        (1460.0, 0.090, 105.0),
        (2140.0, 0.250, 92.0),
        (2890.0, 0.205, 112.0),
        (3780.0, 0.275, 105.0),
        (4890.0, 0.205, 138.0),
        (6240.0, 0.145, 165.0),
        (7950.0, 0.100, 205.0),
        (9800.0, 0.058, 260.0),
    )
    for freq, amp, decay in modes:
        out += modal(t, freq, decay, amp, rise=0.00012)
    out = add_early_reflections(out, tail_s=0.06)
    return fade(normalize(out, 0.90), 1.2)


def make_cushion():
    dur = 0.30
    t = t_axis(dur)
    out = np.zeros_like(t)

    # 1) 橡胶库边的压陷噪声：比球碰球暗得多、略厚（保留手机扬声器可还原的 250~2000Hz）
    out += 0.32 * noise_burst(dur, 220, 1750, 56, 0.00032)
    out += 0.16 * noise_burst(dur, 500, 3200, 135, 0.00020)
    out += 0.055 * noise_burst(dur, 2500, 6500, 280, 0.00015)

    # 2) 库边橡胶 + 木质轨道的低中频模态：厚实“砰”声，衰减比球碰球慢一些
    modes = (
        (125.0, 0.070, 27.0),
        (205.0, 0.210, 32.0),
        (315.0, 0.345, 38.0),
        (470.0, 0.365, 47.0),
        (690.0, 0.255, 60.0),
        (960.0, 0.145, 80.0),
        (1350.0, 0.075, 105.0),
    )
    for freq, amp, decay in modes:
        out += modal(t, freq, decay, amp, rise=0.00035, detune=0.017)
    out = add_early_reflections(out, tail_s=0.08, taps=((9, 0.085), (16, 0.06), (27, 0.04), (42, 0.026)))
    return fade(normalize(out, 0.82), 3.0)


def make_pocket():
    dur = 0.78
    out = np.zeros(int(RATE * dur))

    # 1) 球刚越过袋口、轻碰袋口衬垫的一下软响
    add_event(
        out, 0.000, 0.16,
        modes=((252.0, 0.26, 42.0), (415.0, 0.24, 55.0), (690.0, 0.16, 78.0), (1080.0, 0.085, 110.0)),
        noises=((220, 3600, 0.22, 105, 0.0004),),
    )
    # 2) 球落入袋兜 / 回球道主力闷响：空腔塑料+木质袋座的低中频“咚”
    add_event(
        out, 0.038, 0.34,
        modes=(
            (148.0, 0.280, 22.0), (238.0, 0.365, 28.0), (365.0, 0.325, 36.0),
            (540.0, 0.235, 46.0), (795.0, 0.145, 62.0), (1180.0, 0.080, 84.0),
        ),
        noises=(
            (170, 2600, 0.28, 78, 0.00035),
            (1100, 5200, 0.19, 165, 0.00020),
            (2400, 7200, 0.075, 260, 0.00012),
        ),
    )
    # 3) 球在回球道里弹跳/滚动的几次渐弱碰撞
    rattle = (
        (0.115, 0.22, (430.0, 660.0), 5200, 0.36),
        (0.178, 0.17, (380.0, 585.0, 910.0), 4400, 0.31),
        (0.246, 0.13, (455.0, 720.0), 3900, 0.28),
        (0.326, 0.090, (340.0, 520.0, 820.0), 3200, 0.24),
        (0.420, 0.060, (300.0, 470.0), 2600, 0.22),
        (0.530, 0.038, (275.0, 430.0), 2100, 0.20),
    )
    for delay, amp, freqs, hi, decay in rattle:
        modes = tuple((f * rng.uniform(0.96, 1.04), amp * (0.85 / (i + 1)), decay * rng.uniform(0.86, 1.14)) for i, f in enumerate(freqs))
        add_event(
            out, delay, 0.22,
            modes=modes,
            noises=((220, hi, amp * 0.42, decay * 1.7, 0.00025),),
        )
    # 4) 回球道里的滚动沙沙声：带一点点周期性起伏，缓慢消失
    t = t_axis(dur)
    roll = fft_band(rng.standard_normal(len(t)), 90, 620, 4)
    env = np.clip((t - 0.07) / 0.05, 0.0, 1.0) * exp_env(np.maximum(t - 0.09, 0.0), 7.0)
    env *= 0.82 + 0.18 * np.sin(2.0 * np.pi * 9.0 * t)
    roll = roll / (np.max(np.abs(roll)) + 1e-9) * env
    out += 0.085 * roll

    out = add_early_reflections(out, tail_s=0.09, taps=((11, 0.085), (19, 0.055), (31, 0.035), (47, 0.020)))
    return fade(normalize(out, 0.86), 18.0)


def make_cue_strike():
    dur = 0.12
    t = t_axis(dur)
    out = np.zeros_like(t)

    # 皮头撞击：短促的“啪/笃”，高频比球碰球少、皮头与球杆的低中频更多
    out += 0.42 * noise_burst(dur, 700, 5200, 210, 0.00018)
    out += 0.11 * noise_burst(dur, 200, 1200, 95, 0.00030)
    modes = (
        (310.0, 0.160, 68.0),
        (540.0, 0.220, 82.0),
        (860.0, 0.200, 100.0),
        (1380.0, 0.145, 128.0),
        (2150.0, 0.095, 165.0),
        (3300.0, 0.055, 210.0),
    )
    for freq, amp, decay in modes:
        out += modal(t, freq, decay, amp, rise=0.00022, detune=0.014)
    out = add_early_reflections(out, tail_s=0.055)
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
