import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Landmark, Mail, Phone, MapPin, Instagram, Facebook, Twitter } from 'lucide-react';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';

const Footer = () => {
  const { showToast } = useNotifications();
  const { t } = useLanguage();
  const [email, setEmail] = useState('');

  const handleSubscribe = (e) => {
    e.preventDefault();
    if (!email.trim()) return;
    showToast(t('Thank you for subscribing to our newsletter!', '感谢订阅我们的电子通讯！'), 'success');
    setEmail('');
  };

  return (
    <footer className="bg-luxury-darkBg text-gray-400 pt-16 pb-8 border-t border-gray-800">
      <div className="max-w-7xl mx-auto px-6 grid grid-cols-1 md:grid-cols-4 gap-12 mb-12">
        {/* Branch Info */}
        <div className="flex flex-col gap-4">
          <Link to="/" className="flex items-center gap-2 group">
            <Landmark className="w-8 h-8 text-primary-light" />
            <div>
              <span className="font-serif text-2xl font-bold tracking-wide text-white">{t('EMERALD', '翡翠')}</span>
              <span className="block text-[9px] uppercase tracking-[0.25em] font-medium text-secondary">{t('Resorts & Hotels', '度假村与酒店')}</span>
            </div>
          </Link>
          <p className="text-xs leading-relaxed mt-2">
            {t('Experience the ultimate retreat where luxury merges with the ocean breeze. Our boutique resorts offer unparalleled peace and comfort.', '在海风中放松身心，尽享精品度假村的宁静与舒适。')}
          </p>
          <div className="flex gap-4 mt-2">
            <a href="#" aria-label="Instagram" className="hover:text-primary-light transition"><Instagram className="w-5 h-5" /></a>
            <a href="#" aria-label="Facebook" className="hover:text-primary-light transition"><Facebook className="w-5 h-5" /></a>
            <a href="#" aria-label="Twitter" className="hover:text-primary-light transition"><Twitter className="w-5 h-5" /></a>
          </div>
        </div>

        {/* Quick Links */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('Quick Links', '快速链接')}</h4>
          <ul className="flex flex-col gap-3 text-sm">
            <li><Link to="/" className="hover:text-white transition">{t('Home', '首页')}</Link></li>
            <li><Link to="/about" className="hover:text-white transition">{t('About Our Brand', '品牌故事')}</Link></li>
            <li><Link to="/contact" className="hover:text-white transition">{t('Contact Reservations', '预订咨询')}</Link></li>
            <li><Link to="/login" className="hover:text-white transition">{t('Sign In', '登录')}</Link></li>
            <li><Link to="/register" className="hover:text-white transition">{t('Create Account', '注册账号')}</Link></li>
          </ul>
        </div>

        {/* Contact Info */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('Reservations', '预订咨询')}</h4>
          <ul className="flex flex-col gap-4 text-xs">
            <li className="flex items-center gap-3">
              <MapPin className="w-5 h-5 text-primary-light shrink-0" />
              <span>{t('77 Galle Road, Colombo 00300, Sri Lanka', '斯里兰卡科伦坡加勒路 77 号，邮编 00300')}</span>
            </li>
            <li className="flex items-center gap-3">
              <Phone className="w-5 h-5 text-primary-light shrink-0" />
              <span>+94 11 555 7722</span>
            </li>
            <li className="flex items-center gap-3">
              <Mail className="w-5 h-5 text-primary-light shrink-0" />
              <a href="mailto:reservations@emeraldresorts.lk" className="hover:text-white transition">reservations@emeraldresorts.lk</a>
            </li>
          </ul>
        </div>

        {/* Newsletter */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('Newsletter', '电子通讯')}</h4>
          <p className="text-xs leading-relaxed mb-4">
            {t('Subscribe to receive seasonal promotional offers and exclusive member discounts.', '订阅后可接收当季优惠和会员专享折扣。')}
          </p>
          <form onSubmit={handleSubscribe} className="flex gap-2">
            <input 
              type="email" 
              required
              aria-label={t('Your email address', '你的邮箱地址')}
              placeholder={t('Your email address', '请输入邮箱地址')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="min-w-0 flex-1 px-4 py-2.5 bg-gray-900 border border-gray-800 rounded-xl text-xs text-white focus:outline-none focus:border-primary-light"
            />
            <button type="submit" className="px-4 py-2.5 bg-primary text-white rounded-xl text-xs font-bold hover:bg-primary-dark transition">
              {t('Join', '订阅')}
            </button>
          </form>
        </div>
      </div>

      <div className="max-w-7xl mx-auto px-6 border-t border-gray-800 pt-8 flex flex-col md:flex-row justify-between items-center text-xs">
        <span>&copy; {new Date().getFullYear()} {t('Emerald Resorts & Hotels. All rights reserved.', '翡翠度假村与酒店。保留所有权利。')}</span>
        <div className="flex gap-6 mt-4 md:mt-0">
          <a href="#" className="hover:text-white transition">{t('Privacy Policy', '隐私政策')}</a>
          <a href="#" className="hover:text-white transition">{t('Terms of Service', '服务条款')}</a>
        </div>
      </div>
    </footer>
  );
};

export default Footer;
