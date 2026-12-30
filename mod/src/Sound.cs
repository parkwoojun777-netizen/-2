using System;
using System.Collections.Generic;
using UnityEngine;

namespace YuhanMod
{
    /// <summary>새로 넣은 물건과 몬스터의 짧은 소리. 소리 파일 없이 계산해서 만든다. 게임 설정의 효과음 크기를 따른다.</summary>
    internal static class Sound
    {
        private const int Rate = 22050;
        private static readonly Dictionary<string, AudioClip> Clips = new Dictionary<string, AudioClip>();

        public static void Play(string name, Vector3 at, float volume = 1f)
        {
            AudioClip c;
            if (!Clips.TryGetValue(name, out c) || c == null) Clips[name] = c = Make(name);
            GameAudioSettings.PlayAtPoint(c, at, volume);
        }

        private static AudioClip Make(string name)
        {
            float[] w = Wave(name);
            float peak = 0.001f;
            foreach (float v in w) peak = Mathf.Max(peak, Mathf.Abs(v));
            for (int i = 0; i < w.Length; i++) w[i] *= 0.7f / peak;
            AudioClip c = AudioClip.Create("YuhanMod " + name, w.Length, 1, Rate, false);
            c.SetData(w, 0);
            return c;
        }

        public static float[] Wave(string name)
        {
            System.Random rnd = new System.Random(7);
            Func<float> noise = () => (float)rnd.NextDouble() * 2f - 1f;
            Band a = new Band(), b = new Band();
            float phase = 0f, low = 0f;
            Func<float, float> turn = hz => phase = (phase + hz / Rate) % 1f; // 음높이가 변해도 끊기지 않는 위상
            Func<float> sine = () => Mathf.Sin(phase * 2f * Mathf.PI);
            Func<float, float> soft = k => low += (noise() - low) * k; // 낮은 소리만 남긴 잡음
            switch (name)
            {
                case "문 열기": // 삐걱
                    return Fill(0.55f, t =>
                    {
                        turn(70f + 70f * Mathf.Sin(Mathf.PI * t / 0.55f) + 14f * soft(0.02f));
                        float grain = phase < 0.1f ? 1f - phase * 10f : 0f;
                        return (a.Pass(grain, 640f, 0.985f) + 0.7f * b.Pass(grain, 1480f, 0.98f)) * Mathf.Sqrt(Mathf.Sin(Mathf.PI * Mathf.Clamp01(t / 0.55f)));
                    });
                case "문 닫기": // 탁, 달칵
                    return Fill(0.35f, t =>
                    {
                        turn(105f);
                        float click = t > 0.09f ? noise() * Mathf.Exp((0.09f - t) * 260f) * 0.45f : 0f;
                        return sine() * Mathf.Exp(-t * 26f) + soft(0.35f) * Mathf.Exp(-t * 55f) + click;
                    });
                case "물 내리기": // 쏴아, 꼬르륵
                    return Fill(2.6f, t =>
                    {
                        float rush = Mathf.Clamp01(t / 0.12f) * (t < 1.1f ? 1f : Mathf.Exp((1.1f - t) * 2.8f));
                        float gulp = (t * 7.5f) % 1f, late = Mathf.Clamp01((t - 1.2f) / 0.3f) * Mathf.Clamp01((2.5f - t) / 0.4f);
                        turn(260f + 420f * gulp + 90f * Mathf.Sin(t * 5f));
                        float n = noise();
                        return (a.Pass(n, Mathf.Lerp(1500f, 420f, t / 1.8f), 0.93f) * 0.16f + b.Pass(n, 3200f, 0.75f) * 0.05f) * rush + sine() * Mathf.Sin(Mathf.PI * gulp) * late * 0.22f;
                    });
                case "통통": // 슬라임이 뛰어오름
                    return Fill(0.22f, t =>
                    {
                        turn(170f + 900f * t + 60f * Mathf.Sin(t * 110f));
                        return sine() * Mathf.Sin(Mathf.PI * Mathf.Sqrt(t / 0.22f));
                    });
                case "철퍽": // 내려앉음
                    return Fill(0.2f, t =>
                    {
                        turn(170f - 420f * t);
                        return sine() * Mathf.Exp(-t * 22f) * 0.8f + a.Pass(noise(), 900f - 2200f * t, 0.9f) * Mathf.Exp(-t * 30f) * 0.35f;
                    });
                case "퐁": // 터지며 사라짐
                    return Fill(0.3f, t =>
                    {
                        turn(320f + 2600f * t * t * 8f);
                        return sine() * Mathf.Exp(-t * 16f) + noise() * Mathf.Exp(-t * 120f) * 0.5f;
                    });
                case "찍": // 물방울을 뱉음
                    return Fill(0.16f, t =>
                    {
                        turn(900f - 3600f * t);
                        return sine() * Mathf.Exp(-t * 20f) * 0.7f + a.Pass(noise(), 2400f, 0.9f) * Mathf.Exp(-t * 26f) * 0.4f;
                    });
                case "앗": // 플레이어를 알아챔
                    return Fill(0.32f, t =>
                    {
                        turn(t < 0.09f ? 780f : 1170f);
                        float s = t < 0.09f ? t : t - 0.09f;
                        return (sine() + 0.3f * Mathf.Sin(phase * 4f * Mathf.PI)) * Mathf.Exp(-s * 13f) * Mathf.Clamp01(s * 300f);
                    });
                case "데굴": // 밤송이가 구름
                    return Fill(0.14f, t =>
                    {
                        turn(300f);
                        return sine() * Mathf.Exp(-t * 60f) + b.Pass(noise(), 1100f, 0.92f) * Mathf.Exp(-t * 45f) * 0.4f;
                    });
                default: // "톡": 맞았을 때
                    return Fill(0.16f, t =>
                    {
                        turn(420f - 1500f * t);
                        return sine() * Mathf.Exp(-t * 24f) + soft(0.5f) * Mathf.Exp(-t * 70f) * 0.8f;
                    });
            }
        }

        private static float[] Fill(float seconds, Func<float, float> f)
        {
            float[] w = new float[(int)(seconds * Rate)];
            for (int i = 0; i < w.Length; i++) w[i] = f(i / (float)Rate) * Mathf.Clamp01((w.Length - i) / 200f); // 끝에서 "틱" 소리가 나지 않게 줄인다
            return w;
        }

        /// <summary>정해진 높이의 소리만 울리게 하는 거르개.</summary>
        private sealed class Band
        {
            private float _y1, _y2;

            public float Pass(float x, float hz, float ring)
            {
                float y = x + 2f * ring * Mathf.Cos(2f * Mathf.PI * Mathf.Max(20f, hz) / Rate) * _y1 - ring * ring * _y2;
                _y2 = _y1;
                return _y1 = y;
            }
        }
    }
}
