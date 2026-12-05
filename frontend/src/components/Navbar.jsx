import React, { useState, useEffect } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';
import { translateNotification } from '../i18n/notifications';
import { Bell, LogOut, User as UserIcon, Menu, X, Landmark, Check, Globe } from 'lucide-react';
import { AnimatePresence, motion } from 'framer-motion';

const Navbar = () => {
  const { user, logout, isAuthenticated } = useAuth();
  const { notifications, markAsRead, markAllAsRead } = useNotifications();
  const { language, setLanguage, t } = useLanguage();
  const navigate = useNavigate();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [showNotifDropdown, setShowNotifDropdown] = useState(false);

  const unreadCount = notifications.filter(n => !n.readStatus).length;
  const freshNotifications = notifications.filter(n => !n.readStatus);

  // Close dropdown when switching user/role
  useEffect(() => {
    setShowNotifDropdown(false);
  }, [user]);

  // Automatically close dropdown after 1.5s when notifications become 0
  useEffect(() => {
    if (showNotifDropdown && freshNotifications.length === 0) {
      const timer = setTimeout(() => {
        setShowNotifDropdown(false);
      }, 1500);
      return () => clearTimeout(timer);
    }
  }, [freshNotifications.length, showNotifDropdown]);

  const handleLogout = async () => {
    await logout();
    navigate('/');
  };

  const getDashboardLink = () => {
    if (!user) return '/';
    if (user.role === 'ADMIN') return '/admin';
    if (user.role === 'STAFF') return '/staff';
    return '/dashboard';
  };

  return (
    <nav className="sticky top-0 z-50 w-full glass shadow-sm">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 h-20 flex items-center gap-3">
        {/* Brand Logo */}
        <Link to="/" className="mr-auto flex shrink-0 items-center gap-2 group">
          <Landmark className="w-8 h-8 text-primary group-hover:text-secondary transition-colors duration-300" />
          <div>
            <span className="font-serif text-2xl font-bold tracking-wide text-primary">{t('EMERALD', '翡翠')}</span>
            <span className="block text-[9px] uppercase tracking-[0.25em] font-medium text-secondary">{t('Resorts & Hotels', '度假村与酒店')}</span>
          </div>
        </Link>

        {/* Desktop Links */}
        <div className="hidden md:flex items-center gap-4 lg:gap-8">
          <Link to="/" className="text-sm font-semibold hover:text-primary transition">{t('Home', '首页')}</Link>
          <Link to="/about" className="text-sm font-semibold hover:text-primary transition">{t('About Us', '关于我们')}</Link>
          <Link to="/contact" className="text-sm font-semibold hover:text-primary transition">{t('Contact', '联系我们')}</Link>
          
          {isAuthenticated ? (
            <div className="flex items-center gap-2 lg:gap-6">
              {/* Notification Bell */}
              <div className="relative">
                <button 
                  type="button"
                  aria-label={t('Notifications', '通知')}
                  aria-expanded={showNotifDropdown}
                  onClick={() => setShowNotifDropdown(!showNotifDropdown)}
                  className="relative p-2 text-gray-600 hover:text-primary transition"
                >
                  <Bell className="w-5 h-5" />
                  {unreadCount > 0 && (
                    <span className="absolute top-1 right-1 w-4 h-4 bg-secondary text-white text-[9px] font-bold flex items-center justify-center rounded-full">
                      {unreadCount}
                    </span>
                  )}
                </button>
                
                {/* Notifications Dropdown */}
                <AnimatePresence>
                  {showNotifDropdown && (
                    <motion.div
                      initial={{ opacity: 0, y: 10 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: 10 }}
                      className="absolute right-0 mt-3 w-80 bg-white dark:bg-luxury-darkCard border border-gray-100 rounded-xl shadow-xl overflow-hidden z-[100]"
                    >
                      <div className="p-4 border-b border-gray-100 flex justify-between items-center bg-gray-50">
                        <span className="font-serif font-bold text-gray-800">{t('Notifications', '通知')}</span>
                        {unreadCount > 0 ? (
                          <button 
                            onClick={markAllAsRead}
                            className="text-[10px] text-primary hover:text-primary-dark font-bold uppercase tracking-wider transition"
                          >
                            {t('Clear All', '全部标为已读')}
                          </button>
                        ) : (
                          <span className="text-xs text-gray-400 font-semibold">{t('0 new', '无新通知')}</span>
                        )}
                      </div>
                      <div className="max-h-60 overflow-y-auto">
                        {freshNotifications.length === 0 ? (
                          <div className="p-6 text-center text-xs text-gray-400">{t('No new messages', '暂无新消息')}</div>
                        ) : (
                          freshNotifications.map((n) => {
                            const { title, message } = translateNotification(language, n.title, n.message);
                            return (
                              <div
                                key={n.notificationId}
                                className="p-4 border-b border-gray-50 text-xs flex justify-between items-center gap-3 hover:bg-luxury-bg transition bg-primary/5 font-semibold"
                              >
                                <div className="flex-1">
                                  <div className="text-gray-800 font-bold mb-0.5">{title}</div>
                                  <div className="text-gray-500 font-normal">{message}</div>
                                </div>
                                <button
                                  onClick={() => markAsRead(n.notificationId)}
                                  className="p-1.5 hover:bg-primary/10 text-primary hover:text-primary-dark rounded-full transition shrink-0"
                                  title={t('Mark as Read', '标为已读')}
                                >
                                  <Check className="w-4 h-4" />
                                </button>
                              </div>
                            );
                          })
                        )}
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>

              {/* Profile Link */}
              <Link 
                to={getDashboardLink()} 
                className="flex items-center gap-2 px-4 py-2 bg-primary text-white rounded-full text-xs font-bold hover:bg-primary-dark transition"
              >
                <UserIcon className="w-4 h-4" />
                <span>{t(`Dashboard (${user.firstName})`, `工作台（${user.firstName}）`)}</span>
              </Link>
              
              <button 
                onClick={handleLogout}
                className="text-gray-600 hover:text-red-500 transition p-2"
                title={t('Logout', '退出登录')}
              >
                <LogOut className="w-5 h-5" />
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-4">
              <Link to="/login" className="text-sm font-semibold text-gray-700 hover:text-primary transition">{t('Sign In', '登录')}</Link>
              <Link 
                to="/register" 
                className="px-5 py-2.5 bg-secondary text-white rounded-full text-xs font-bold hover:bg-secondary-dark transition-all duration-300 shadow-md hover:shadow-lg"
              >
                {t('Book Now', '立即预订')}
              </Link>
            </div>
          )}
        </div>

        <button
          type="button"
          aria-label={t('Switch to Chinese', '切换到英文')}
          title={t('Switch to Chinese', '切换到英文')}
          onClick={() => setLanguage(language === 'en' ? 'zh-CN' : 'en')}
          className="flex min-h-10 shrink-0 items-center gap-1.5 rounded-full px-2.5 text-xs font-semibold text-gray-700 transition hover:bg-primary/10 hover:text-primary focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary"
        >
          <Globe aria-hidden="true" className="h-[18px] w-[18px]" />
          <span lang={language}>{t('EN', '中文')}</span>
        </button>

        {/* Mobile Hamburger Toggle */}
        <button 
          type="button"
          aria-label={mobileMenuOpen ? t('Close menu', '关闭菜单') : t('Open menu', '打开菜单')}
          aria-expanded={mobileMenuOpen}
          onClick={() => setMobileMenuOpen(!mobileMenuOpen)}
          className="md:hidden p-2 text-gray-700"
        >
          {mobileMenuOpen ? <X className="w-6 h-6" /> : <Menu className="w-6 h-6" />}
        </button>
      </div>

      {/* Mobile Menu Panel */}
      <AnimatePresence>
        {mobileMenuOpen && (
          <motion.div
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            className="md:hidden border-t border-gray-100 bg-white"
          >
            <div className="px-6 py-4 flex flex-col gap-4">
              <Link to="/" onClick={() => setMobileMenuOpen(false)} className="text-sm font-semibold hover:text-primary">{t('Home', '首页')}</Link>
              <Link to="/about" onClick={() => setMobileMenuOpen(false)} className="text-sm font-semibold hover:text-primary">{t('About Us', '关于我们')}</Link>
              <Link to="/contact" onClick={() => setMobileMenuOpen(false)} className="text-sm font-semibold hover:text-primary">{t('Contact', '联系我们')}</Link>
              {isAuthenticated ? (
                <>
                  <Link to={getDashboardLink()} onClick={() => setMobileMenuOpen(false)} className="text-sm font-semibold text-primary">{t('Dashboard', '工作台')}</Link>
                  <button onClick={() => { handleLogout(); setMobileMenuOpen(false); }} className="text-left text-sm font-semibold text-red-500">{t('Sign Out', '退出登录')}</button>
                </>
              ) : (
                <>
                  <Link to="/login" onClick={() => setMobileMenuOpen(false)} className="text-sm font-semibold">{t('Sign In', '登录')}</Link>
                  <Link to="/register" onClick={() => setMobileMenuOpen(false)} className="py-2.5 bg-primary text-white rounded-xl text-center text-xs font-bold">{t('Register Now', '立即注册')}</Link>
                </>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </nav>
  );
};

export default Navbar;
