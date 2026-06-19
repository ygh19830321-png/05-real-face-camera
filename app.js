const video = document.querySelector("#camera");
const canvas = document.querySelector("#snapshotCanvas");
const permissionPanel = document.querySelector("#permissionPanel");
const startButton = document.querySelector("#startButton");
const realModeButton = document.querySelector("#realModeButton");
const mirrorModeButton = document.querySelector("#mirrorModeButton");
const switchButton = document.querySelector("#switchButton");
const captureButton = document.querySelector("#captureButton");
const downloadLink = document.querySelector("#downloadLink");
const capturedImage = document.querySelector("#capturedImage");
const previewCard = document.querySelector("#previewCard");
const statusPill = document.querySelector("#statusPill");
const captionText = document.querySelector("#captionText");
const appShell = document.querySelector(".app-shell");
const chromeToggleButton = document.querySelector("#chromeToggleButton");

let stream;
let facingMode = "user";
let isMirrored = false;

const setStatus = (message, isError = false) => {
  statusPill.textContent = message;
  statusPill.style.color = isError ? "var(--danger)" : "var(--text)";
};

const stopStream = () => {
  if (!stream) return;
  for (const track of stream.getTracks()) {
    track.stop();
  }
};

const startCamera = async () => {
  stopStream();

  try {
    stream = await navigator.mediaDevices.getUserMedia({
      audio: false,
      video: {
        facingMode,
        width: { ideal: 1440 },
        height: { ideal: 1920 },
      },
    });

    video.srcObject = stream;
    permissionPanel.classList.add("hidden");
    setStatus(isMirrored ? "거울 보기" : "실제 보기");
  } catch (error) {
    const isMissingApi = !navigator.mediaDevices?.getUserMedia;
    setStatus(isMissingApi ? "카메라 API를 사용할 수 없음" : "카메라 권한이 필요함", true);
    permissionPanel.classList.remove("hidden");
  }
};

const setMirrorMode = (nextMirrored) => {
  isMirrored = nextMirrored;
  video.classList.toggle("mirrored", isMirrored);
  realModeButton.classList.toggle("active", !isMirrored);
  mirrorModeButton.classList.toggle("active", isMirrored);
  setStatus(isMirrored ? "거울 보기" : "실제 보기");
};

const drawCurrentFrame = () => {
  const width = video.videoWidth;
  const height = video.videoHeight;

  if (!width || !height) {
    setStatus("카메라 준비 중", true);
    return null;
  }

  canvas.width = width;
  canvas.height = height;

  const context = canvas.getContext("2d");
  context.save();

  if (isMirrored) {
    context.translate(width, 0);
    context.scale(-1, 1);
  }

  context.drawImage(video, 0, 0, width, height);
  context.restore();

  return canvas.toDataURL("image/png");
};

const capturePhoto = () => {
  const dataUrl = drawCurrentFrame();
  if (!dataUrl) return;

  capturedImage.src = dataUrl;
  downloadLink.href = dataUrl;
  downloadLink.classList.remove("disabled");
  previewCard.hidden = false;
  captionText.textContent = isMirrored ? "거울 보기로 촬영됨" : "실제 보기로 촬영됨";
  setStatus("촬영 완료");
};

startButton.addEventListener("click", startCamera);
captureButton.addEventListener("click", capturePhoto);
realModeButton.addEventListener("click", () => setMirrorMode(false));
mirrorModeButton.addEventListener("click", () => setMirrorMode(true));
chromeToggleButton.addEventListener("click", () => {
  const isHidden = appShell.classList.toggle("chrome-hidden");
  chromeToggleButton.setAttribute("aria-label", isHidden ? "화면 표시 보이기" : "화면 표시 숨기기");
});

switchButton.addEventListener("click", async () => {
  facingMode = facingMode === "user" ? "environment" : "user";
  await startCamera();
});

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("sw.js").catch(() => {});
  });
}
