import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { Mail, Phone, MapPin } from 'lucide-react';
import { XiaohongshuIcon, DouyinIcon, BilibiliIcon } from './BrandIcons';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';

const Footer = () => {
  const { showToast } = useNotifications();
  const { t } = useLanguage();
  const [email, setEmail] = useState('');

  const handleSubscribe = (e) => {
    e.preventDefault();
    if (!email.trim()) return;
    showToast(t('footer.subscribeSuccess'), 'success');
    setEmail('');
  };

  return (
    <footer className="bg-luxury-darkBg text-gray-400 pt-16 pb-8 border-t border-gray-800">
      <div className="max-w-7xl mx-auto px-6 grid grid-cols-1 md:grid-cols-4 gap-12 mb-12">
        {/* Branch Info */}
        <div className="flex flex-col gap-4">
          <Link to="/" className="flex items-center gap-2 group">
            <span className="flex items-center justify-center w-12 h-12 rounded-xl bg-luxury-bg shrink-0">
              <img src="/brand/logo-mark.webp" alt="" aria-hidden="true" className="w-8 h-8 object-contain" />
            </span>
            <div>
              <span className="font-serif text-2xl font-bold tracking-wide text-white">{t('brand.name')}</span>
              <span className="block text-[9px] uppercase tracking-[0.25em] font-medium text-accent-gold">{t('brand.sub')}</span>
            </div>
          </Link>
          <p className="text-xs leading-relaxed mt-2">
            {t('footer.tagline')}
          </p>
          <div className="flex gap-4 mt-2">
            <a href="#" aria-label="小红书" title="小红书" className="hover:opacity-80 transition"><XiaohongshuIcon className="w-5 h-5" /></a>
            <a href="#" aria-label="抖音" title="抖音" className="hover:opacity-80 transition"><DouyinIcon className="w-5 h-5" /></a>
            <a href="#" aria-label="哔哩哔哩" title="哔哩哔哩" className="hover:opacity-80 transition"><BilibiliIcon className="w-5 h-5" /></a>
          </div>
        </div>

        {/* Quick Links */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('footer.quickLinks')}</h4>
          <ul className="flex flex-col gap-3 text-sm">
            <li><Link to="/" className="hover:text-white transition">{t('nav.home')}</Link></li>
            <li><Link to="/about" className="hover:text-white transition">{t('footer.aboutBrand')}</Link></li>
            <li><Link to="/contact" className="hover:text-white transition">{t('footer.contactReservations')}</Link></li>
            <li><Link to="/login" className="hover:text-white transition">{t('footer.signIn')}</Link></li>
            <li><Link to="/register" className="hover:text-white transition">{t('footer.createAccount')}</Link></li>
          </ul>
        </div>

        {/* Contact Info */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('footer.reservations')}</h4>
          <ul className="flex flex-col gap-4 text-xs">
            <li className="flex items-center gap-3">
              <MapPin className="w-5 h-5 text-primary-light shrink-0" />
              <span>{t('footer.address')}</span>
            </li>
            <li className="flex items-center gap-3">
              <Phone className="w-5 h-5 text-primary-light shrink-0" />
              <span>+86 138 6888 7722</span>
            </li>
            <li className="flex items-center gap-3">
              <Mail className="w-5 h-5 text-primary-light shrink-0" />
              <a href="mailto:reservations@lantinghotel.com" className="hover:text-white transition">reservations@lantinghotel.com</a>
            </li>
          </ul>
        </div>

        {/* Newsletter */}
        <div>
          <h4 className="font-serif text-lg font-bold text-white mb-6">{t('footer.newsletter')}</h4>
          <p className="text-xs leading-relaxed mb-4">
            {t('footer.newsletterDesc')}
          </p>
          <form onSubmit={handleSubscribe} className="flex gap-2">
            <input
              type="email"
              required
              placeholder={t('footer.emailPlaceholder')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="flex-1 px-4 py-2.5 bg-gray-900 border border-gray-800 rounded-xl text-xs text-white focus:outline-none focus:border-primary-light"
            />
            <button type="submit" className="px-4 py-2.5 bg-primary text-white rounded-xl text-xs font-bold hover:bg-primary-dark transition">
              {t('footer.join')}
            </button>
          </form>
        </div>
      </div>

      <div className="max-w-7xl mx-auto px-6 border-t border-gray-800 pt-8 flex flex-col md:flex-row justify-between items-center text-xs">
        <span>{t('footer.copyright', { year: new Date().getFullYear() })}</span>
        <div className="flex gap-6 mt-4 md:mt-0">
          <a href="#" className="hover:text-white transition">{t('footer.privacy')}</a>
          <a href="#" className="hover:text-white transition">{t('footer.terms')}</a>
        </div>
      </div>
    </footer>
  );
};

export default Footer;
