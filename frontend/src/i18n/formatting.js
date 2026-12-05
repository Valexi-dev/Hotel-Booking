export const defaultLanguage = 'en';
export const languageKey = 'hotel-booking-language';

export const isLanguage = (value) => value === 'en' || value === 'zh-CN';

const labels = {
  PENDING: '待确认',
  CONFIRMED: '已确认',
  CHECKED_IN: '已入住',
  CHECKED_OUT: '已退房',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  CANCELED: '已取消',
  AVAILABLE: '可预订',
  BOOKED: '已预订',
  OCCUPIED: '入住中',
  CLEANING: '清洁中',
  MAINTENANCE: '维护中',
  OUT_OF_SERVICE: '暂停使用',
  ACTIVE: '正常',
  INACTIVE: '停用',
  EXPIRED: '已过期',
  SUSPENDED: '已停用',
  SUCCESS: '成功',
  FAILED: '失败',
  REFUNDED: '已退款',
  PAID: '已支付',
  UNPAID: '未支付',
  ADMIN: '管理员',
  STAFF: '员工',
  CUSTOMER: '客户',
  CREDIT_CARD: '信用卡',
  DEBIT_CARD: '借记卡',
  CASH: '现金',
  BANK_TRANSFER: '银行转账',
};

export function translateStatus(language, value) {
  if (typeof value !== 'string' || !value) return value;
  const code = value.toUpperCase().replace(/\s+/g, '_');
  if (language === 'zh-CN' && Object.hasOwn(labels, code)) return labels[code];
  return value.replaceAll('_', ' ');
}

export function formatDate(language, value, options) {
  if (value == null || value === '') return '—';
  // A reservation's date-only value is a calendar date, independent of the browser's time zone.
  const isCalendarDate = typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value);
  const date = new Date(isCalendarDate ? `${value}T00:00:00Z` : value);
  if (Number.isNaN(date.getTime())) return '—';
  const dateOptions = isCalendarDate ? { ...options, timeZone: 'UTC' } : options;
  return new Intl.DateTimeFormat(language, dateOptions).format(date);
}

export function formatNumber(language, value, options) {
  if (value == null || value === '' || !Number.isFinite(Number(value))) return '—';
  return new Intl.NumberFormat(language, options).format(Number(value));
}

export function dateInputValue(date = new Date()) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}
