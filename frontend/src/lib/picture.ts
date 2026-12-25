/** The square to keep: centred, but nearer the top of a tall photo, where the face usually is. */
export function cropSquare(width: number, height: number) {
  const size = Math.min(width, height);
  return { size, x: (width - size) / 2, y: (height - size) * 0.25 };
}

/** Turns any photo the browser can open into a small square JPEG. This also drops its location data. */
export async function toAvatar(file: File, side = 512): Promise<Blob> {
  let img: ImageBitmap;
  try {
    img = await createImageBitmap(file);
  } catch {
    throw new Error("This picture can't be opened here. Please choose a JPEG or PNG.");
  }
  const { size, x, y } = cropSquare(img.width, img.height);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = Math.min(side, size);
  const ctx = canvas.getContext("2d")!;
  ctx.fillStyle = "#fff"; // behind see-through pictures
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.imageSmoothingQuality = "high";
  ctx.drawImage(img, x, y, size, size, 0, 0, canvas.width, canvas.height);
  img.close();
  return new Promise((ok, no) => canvas.toBlob((b) => (b ? ok(b) : no(new Error("Couldn't prepare this picture"))), "image/jpeg", 0.85));
}
