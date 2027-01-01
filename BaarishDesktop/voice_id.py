import json
from pathlib import Path
import numpy as np

VOICEPRINT_PATH = Path.home() / ".baarish_voiceprint.json"


def _hz_to_mel(hz):
    return 2595.0 * np.log10(1.0 + hz / 700.0)


def _mel_to_hz(mel):
    return 700.0 * (10.0 ** (mel / 2595.0) - 1.0)


def _mel_filterbank(n_fft=512, sr=16000, n_mels=24, fmin=80.0, fmax=7600.0):
    mels = np.linspace(_hz_to_mel(fmin), _hz_to_mel(fmax), n_mels + 2)
    hz = _mel_to_hz(mels)
    bins = np.floor((n_fft + 1) * hz / sr).astype(int)
    fb = np.zeros((n_mels, n_fft // 2 + 1), dtype=np.float32)
    for m in range(1, n_mels + 1):
        left, center, right = bins[m - 1], bins[m], bins[m + 1]
        for k in range(left, center):
            if center > left:
                fb[m - 1, k] = (k - left) / (center - left)
        for k in range(center, right):
            if right > center:
                fb[m - 1, k] = (right - k) / (right - center)
    return fb


_MEL_FB = _mel_filterbank()
_N_MELS = 24
_N_CEPS = 15
_DCT = np.cos(np.pi / _N_MELS * (np.arange(1, _N_CEPS + 1)[:, None]) * (np.arange(_N_MELS)[None, :] + 0.5)).astype(np.float32)
_WIN = np.hamming(400).astype(np.float32)
class VoiceID:
    def __init__(self):
        self.enabled = False
        self.threshold = 0.80
        self.embedding = None
        self.load()

    def load(self):
        if VOICEPRINT_PATH.exists():
            try:
                data = json.loads(VOICEPRINT_PATH.read_text(encoding="utf-8"))
                self.enabled = bool(data.get("enabled", False))
                self.threshold = float(data.get("threshold", 0.80))
                vec = data.get("embedding")
                self.embedding = np.array(vec, dtype=np.float32) if vec else None
            except Exception:
                pass

    def save(self):
        payload = {
            "enabled": self.enabled,
            "threshold": self.threshold,
            "embedding": self.embedding.tolist() if self.embedding is not None else None,
        }
        VOICEPRINT_PATH.write_text(json.dumps(payload), encoding="utf-8")

    def extract_embedding(self, pcm16_bytes: bytes) -> np.ndarray | None:
        samples = np.frombuffer(pcm16_bytes, dtype=np.int16).astype(np.float32) / 32768.0
        if len(samples) < 1600:
            return None
        frames = []
        step, size = 160, 400
        rms_list = []
        for start in range(0, len(samples) - size, step):
            fr = samples[start:start + size]
            rms_list.append(float(np.sqrt(np.mean(fr * fr))))
        if not rms_list:
            return None
        gate = max(0.012, max(rms_list) * 0.14)
        for idx, start in enumerate(range(0, len(samples) - size, step)):
            if rms_list[idx] < gate:
                continue
            fr = samples[start:start + size] * _WIN
            spec = np.abs(np.fft.rfft(fr, n=512)) ** 2
            mel = np.log(np.maximum(1e-9, _MEL_FB @ spec))
            ceps = _DCT @ mel
            frames.append(ceps)
        if len(frames) < 8:
            return None
        mat = np.stack(frames, axis=0)
        vec = np.concatenate([np.mean(mat, axis=0), np.std(mat, axis=0) * 0.5])
        norm = np.linalg.norm(vec)
        return (vec / norm) if norm > 1e-8 else None

    def enroll(self, pcm_samples: list[bytes]) -> bool:
        vecs = [self.extract_embedding(p) for p in pcm_samples]
        vecs = [v for v in vecs if v is not None]
        if len(vecs) < 2:
            return False
        avg = np.mean(np.stack(vecs, axis=0), axis=0)
        norm = np.linalg.norm(avg)
        if norm <= 1e-8:
            return False
        self.embedding = avg / norm
        self.enabled = True
        self.save()
        return True

    def verify(self, pcm16_bytes: bytes) -> tuple[bool, float]:
        if not self.enabled or self.embedding is None:
            return True, 100.0
        vec = self.extract_embedding(pcm16_bytes)
        if vec is None:
            return False, 0.0
        sim = float(np.clip(np.dot(self.embedding, vec), 0.0, 1.0))
        return sim >= self.threshold, round(sim * 100.0, 1)
