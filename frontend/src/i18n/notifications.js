import { translateStatus } from './formatting.js';
import { translateData } from './catalog.js';

// Older and current notifications share the same persisted English templates.
const templates = {
  'New Booking Reservation': {
    title: '新预订待付款',
    pattern: /^Your reservation at (?<hotel>.+), Room (?<room>.+) is pending payment\.$/s,
    render: ({ hotel, room }) => `您预订的 ${translateData('zh-CN', hotel)} ${room} 号客房尚未付款。`,
  },
  'New Booking Created': {
    title: '有新预订',
    pattern: /^Customer (?<guest>.+) created booking ID #(?<bookingId>\d+) for (?<hotel>.+)\.$/s,
    render: ({ guest, bookingId, hotel }) => `客户 ${guest} 创建了 ${translateData('zh-CN', hotel)} 的预订 #${bookingId}。`,
  },
  'Booking Refund Processed': {
    title: '预订退款已处理',
    pattern: /^Your payment of LKR (?<amount>-?\d+(?:\.\d+)?(?:E[+-]?\d+)?) for Room (?<room>.+) has been successfully refunded to your original payment method\.$/s,
    render: ({ amount, room }) => `${room} 号客房的款项 ${amount} 斯里兰卡卢比已原路退回。`,
  },
  'Booking Status Updated': {
    title: '预订状态已更新',
    pattern: /^Your booking reservation status for Room (?<room>.+) has been updated to (?<status>PENDING|CONFIRMED|CHECKED_IN|CANCELLED|COMPLETED)\.$/s,
    render: ({ room, status }) => `您的 ${room} 号客房预订状态已更新为「${translateStatus('zh-CN', status)}」。`,
  },
  'Booking Status Changed': {
    title: '预订状态变更',
    pattern: /^Booking ID #(?<bookingId>\d+) status updated to (?<status>PENDING|CONFIRMED|CHECKED_IN|CANCELLED|COMPLETED)\.$/,
    render: ({ bookingId, status }) => `预订 #${bookingId} 的状态已更新为「${translateStatus('zh-CN', status)}」。`,
  },
  'Booking Payment Confirmed': {
    title: '预订付款已确认',
    pattern: /^Your payment of LKR (?<amount>-?\d+(?:\.\d+)?(?:E[+-]?\d+)?) for Room (?<room>.+?) at (?<hotel>.+) is successful\.$/s,
    render: ({ amount, room, hotel }) => `您已支付 ${translateData('zh-CN', hotel)} ${room} 号客房的款项，共 ${amount} 斯里兰卡卢比。`,
  },
  'Refund Processed': {
    title: '退款已处理',
    pattern: /^Your refund of \$(?<amount>-?\d+(?:\.\d+)?(?:E[+-]?\d+)?) for Booking ID: (?<bookingId>\d+) has been processed\.$/,
    render: ({ amount, bookingId }) => `预订 #${bookingId} 的退款 $${amount} 已处理。`,
  },
};

export function translateNotification(language, title, message) {
  if (language === 'zh-CN' && typeof message === 'string' && Object.hasOwn(templates, title)) {
    const template = templates[title];
    const match = template.pattern.exec(message);
    if (match?.[0] === message) {
      return { title: template.title, message: template.render(match.groups) };
    }
  }
  return { title, message };
}
