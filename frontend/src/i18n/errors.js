const messages = {
  'Bad credentials': '邮箱或密码不正确。',
  'Login failed. Please check credentials.': '登录失败，请检查邮箱和密码。',
  'Registration failed. Please try again.': '注册失败，请重试。',
  'Error: Email is already in use!': '该邮箱已注册。',
  'Error: Invalid Role specified!': '所选角色无效。',
  'Invalid or expired refresh token': '登录已过期，请重新登录。',
  'Check-out date must be after check-in date.': '退房日期必须晚于入住日期。',
  'Room is not available for the selected dates.': '所选日期内该客房不可预订。',
  'This promotion code is not active yet.': '此优惠码尚未生效。',
  'This promotion code has expired.': '此优惠码已过期。',
  'Payment can only be processed for PENDING bookings.': '只有待确认的订单可以支付。',
  'Invalid Credit Card details submitted.': '信用卡信息无效，请检查后重试。',
  'Only completed payments can be refunded.': '只有已完成的付款可以退款。',
  'Staff email is already in use.': '该员工邮箱已被使用。',
  'Email is already in use by another user.': '该邮箱已被其他用户使用。',
  'Email is already in use by another staff member.': '该邮箱已被其他员工使用。',
  'Only customers with a COMPLETED stay at this hotel may write a review.': '只有在该酒店完成入住的客户才能发表评价。',
  'Failed to update profile.': '更新个人资料失败。',
};

const messagesWithValue = [
  [/^Hotel not found with id: (.+)$/, '找不到编号为 $1 的酒店。'],
  [/^Room not found with id: (.+)$/, '找不到编号为 $1 的客房。'],
  [/^User not found with id: (.+)$/, '找不到编号为 $1 的用户。'],
  [/^Promotion not found with id: (.+)$/, '找不到编号为 $1 的优惠活动。'],
  [/^Payment amount does not match booking total amount of: (.+)$/, '付款金额与订单总额 $1 不一致。'],
];

export function translateError(language, error, englishFallback, chineseFallback) {
  const message = typeof error === 'string' ? error : error?.response?.data?.message;
  if (language === 'en') return message || englishFallback;
  if (typeof message === 'string') {
    if (Object.hasOwn(messages, message)) return messages[message];
    for (const [pattern, replacement] of messagesWithValue) {
      if (pattern.test(message)) return message.replace(pattern, replacement);
    }
    if (/\p{Script=Han}/u.test(message)) return message;
  }
  return chineseFallback;
}
