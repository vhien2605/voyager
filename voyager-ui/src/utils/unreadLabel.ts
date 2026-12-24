/** Nhãn đọc được của chuông; máy chủ ngừng đếm ở 100. */
export const unreadLabel = (unread: number) =>
  unread ? `Thông báo, ${unread > 99 ? 'hơn 99' : unread} chưa đọc` : 'Thông báo'
