export function Brand() {
  return (
    <span className="brand">
      <img src={`${import.meta.env.BASE_URL}doodle-qr.svg`} alt="" width="32" height="32" />
      <span>Doodle QR</span>
    </span>
  )
}
