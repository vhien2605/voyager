/** Tối thiểu 2 ký tự, không tính @ ở đầu; cùng quy tắc với API. */
export const searchable = (text: string) => [...text.trim().replace(/^@/, '').trim()].length >= 2
