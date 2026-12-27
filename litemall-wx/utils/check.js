function isValidPhone(str) {
  return /^1[3-9]\d{9}$/.test(str);
}

module.exports = {
  isValidPhone
}