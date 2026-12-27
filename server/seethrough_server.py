"""A server for the See-through phone app, for a PC with an NVIDIA GPU.

It wraps the project's own command line: every picture the phone sends becomes one run of
`inference_psd.py`, or of one of its low-memory variants, and the PSDs that run writes go back.

Start it in the Python environment See-through was installed into. README.md has the steps.
"""

import argparse
import importlib.util
import os
import queue
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
from collections import deque
from pathlib import Path

os.environ.setdefault("GRADIO_ANALYTICS_ENABLED", "False")

try:
    import gradio as gr
except ImportError:
    sys.exit("gradio가 필요해요. 먼저 설치해 주세요: pip install gradio")

FULL_MODELS = ["layerdifforg/seethroughv0.0.2_layerdiff3d", "24yearsold/seethroughv0.0.1_marigold"]
SMALL_MODELS = ["24yearsold/seethroughv0.0.2_layerdiff3d_nf4", "24yearsold/seethroughv0.0.1_marigold_nf4"]

# Ways to run the project, from the most GPU memory to the least: script, extra arguments, models.
MODES = {
    "normal": ("inference_psd.py", [], FULL_MODELS),
    "offload": ("inference_psd.py", ["--group_offload"], FULL_MODELS),
    "nf4": ("inference_psd_quantized.py", [], SMALL_MODELS),
    "blockswap": ("inference_psd_blockswap.py", [], FULL_MODELS),
}

STEPS = 30  # of each of the two diffusion passes, body then head
STEP_BAR = re.compile(rf"\b(\d+)/{STEPS} \[")
ANY_BAR = re.compile(r"\d+%\|")


def gpu_memory_gb():
    """Memory of the largest NVIDIA GPU, or None when there is none to ask."""
    query = ["nvidia-smi", "--query-gpu=memory.total", "--format=csv,noheader,nounits"]
    try:
        found = subprocess.run(query, capture_output=True, text=True, check=True).stdout
        return max(int(line) for line in found.split()) / 1024
    except (OSError, ValueError, subprocess.CalledProcessError):
        return None


def pick_mode(memory):
    """The thresholds follow the project's README: 12-16 GB, about 10 GB, about 8 GB."""
    if memory is None or memory >= 15:
        return "normal"
    if memory >= 11:
        return "offload"
    return "nf4" if importlib.util.find_spec("bitsandbytes") else "blockswap"


class Progress:
    """Turns the script's output into one number from 0 to 1."""

    def __init__(self):
        self.fraction = 0.0
        self._pass = 0
        self._step = 0

    def read(self, line):
        if bar := STEP_BAR.search(line):
            step = int(bar[1])
            if step < self._step:
                self._pass += 1
            self._step = step
            self.fraction = max(self.fraction, 0.9 * min(1.0, (self._pass + step / STEPS) / 2))
        elif "running marigold" in line.lower():
            self.fraction = 0.92


def explain(output):
    """Boils a failed run down to a sentence for the phone."""
    text = "\n".join(output)
    if "out of memory" in text.lower():
        return "GPU 메모리가 부족해요. 해상도를 낮추거나, PC에서 서버를 --mode nf4로 다시 켜 주세요."
    return output[-1].strip() if output else "원본 프로그램이 아무 말 없이 멈췄어요."


def run(command, project):
    """Runs one separation. Yields its progress at least once a second, so a caller can stop it."""
    process = subprocess.Popen(
        command,
        cwd=project,
        env={**os.environ, "PYTHONIOENCODING": "utf-8", "PYTHONUNBUFFERED": "1"},
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        encoding="utf-8",
        errors="replace",
    )
    lines = queue.Queue()

    def pump():
        for line in process.stdout:
            lines.put(line)
        lines.put(None)

    threading.Thread(target=pump, daemon=True).start()
    progress, output = Progress(), deque(maxlen=40)
    try:
        while True:
            try:
                line = lines.get(timeout=1)
            except queue.Empty:
                yield progress.fraction
                continue
            if line is None:
                break
            progress.read(line)
            if line.strip() and not ANY_BAR.search(line):
                output.append(line)
                print(line, end="", flush=True)
            yield progress.fraction
        if process.wait() != 0:
            raise gr.Error(explain(output))
    finally:
        # Also reached when the phone cancels or loses its connection: free the GPU at once.
        process.kill()
        process.wait()


def make_app(project, mode):
    script, extra, _ = MODES[mode]

    def separate(picture, resolution, seed, left_right, progress=gr.Progress()):
        if picture is None:
            raise gr.Error("그림을 먼저 올려 주세요.")
        # The folder goes away once Gradio has taken its copy of the last results yielded.
        with tempfile.TemporaryDirectory(prefix="see-through-", ignore_cleanup_errors=True) as folder:
            source = Path(folder, "picture").with_suffix(Path(picture).suffix)
            shutil.copyfile(picture, source)
            command = [
                sys.executable, str(Path("inference", "scripts", script)),
                "--srcp", str(source), "--save_dir", folder, "--save_to_psd",
                "--resolution", str(int(resolution)), "--seed", str(int(seed)), *extra,
            ]
            if left_right:
                command.append("--tblr_split")
            for fraction in run(command, project):
                progress(fraction)
                yield None, None
            layers, depth = Path(folder, "picture.psd"), Path(folder, "picture_depth.psd")
            if not layers.exists():
                raise gr.Error("원본 프로그램이 PSD를 만들지 못했어요.")
            yield str(layers), str(depth) if depth.exists() else None

    with gr.Blocks(title="See-through", delete_cache=(3600, 86400)) as app:
        gr.Markdown("# See-through\n그림 한 장을 레이어로 나눠 PSD로 만들어요.")
        with gr.Row():
            # No image_mode: with one, Gradio would recompress the picture on the way in.
            picture = gr.Image(label="그림", type="filepath", image_mode=None)
            with gr.Column():
                resolution = gr.Slider(768, 1536, value=1280, step=64, label="Resolution")
                seed = gr.Number(value=42, precision=0, label="Seed")
                left_right = gr.Checkbox(value=True, label="Left-right split")
                start = gr.Button("나누기 시작", variant="primary")
        with gr.Row():
            layers = gr.File(label="PSD")
            depth = gr.File(label="깊이 PSD")
        start.click(separate, [picture, resolution, seed, left_right], [layers, depth], api_name="separate")
    return app


def download_models(names):
    """Fetches the models now, with progress on this screen, instead of during the first job."""
    from huggingface_hub import snapshot_download

    for name in names:
        print(f"모델 확인 중: {name}", flush=True)
        snapshot_download(name)


def lan_address():
    """This PC's address on the home network. Connecting a UDP socket sends nothing."""
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as probe:
        try:
            probe.connect(("192.0.2.1", 9))
            return probe.getsockname()[0]
        except OSError:
            return "127.0.0.1"


def main():
    parser = argparse.ArgumentParser(description="See-through 앱이 연결할 PC 서버")
    parser.add_argument("project", nargs="?", type=Path, default=Path("."), help="See-through 원본 폴더 (기본: 현재 폴더)")
    parser.add_argument("--mode", choices=MODES, help="GPU 메모리 사용 방식 (기본: GPU에 맞춰 자동으로 선택)")
    parser.add_argument("--port", type=int, help="포트 번호 (기본: 7860부터 비어 있는 번호)")
    parser.add_argument("--share", action="store_true", help="집 밖에서도 쓸 수 있는 임시 인터넷 주소 만들기")
    parser.add_argument("--skip-download", action="store_true", help="모델을 미리 내려받지 않기")
    args = parser.parse_args()
    sys.stdout.reconfigure(errors="replace")  # a Korean Windows console cannot show every character

    project = args.project.resolve()
    if not (project / "inference" / "scripts" / "inference_psd.py").exists():
        sys.exit(f"{project}은(는) See-through 원본 폴더가 아니에요. 폴더 경로를 뒤에 붙여 주세요.")

    memory = gpu_memory_gb()
    mode = args.mode or pick_mode(memory)
    print(f"GPU 메모리: {f'{memory:.0f}GB' if memory else 'NVIDIA GPU를 찾지 못했어요'}, 실행 방식: {mode}")
    if not args.skip_download:
        download_models(MODES[mode][2])

    app = make_app(project, mode)
    _, _, public = app.queue().launch(
        server_name="0.0.0.0", server_port=args.port, share=args.share, prevent_thread_lock=True, quiet=True,
    )
    print("\n준비됐어요. 앱의 설정에서 ‘내 PC’를 고르고 이 주소를 입력하세요.")
    print(f"  같은 Wi-Fi에서: http://{lan_address()}:{app.server_port}")
    if public:
        print(f"  집 밖에서도: {public}")
    print("끄려면 Ctrl+C를 누르세요.\n", flush=True)
    app.block_thread()


if __name__ == "__main__":
    main()
