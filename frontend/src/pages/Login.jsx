import React, { useState } from 'react';
import { useNavigate, useLocation, Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { useNotifications } from '../context/NotificationContext';
import { Mail, Lock, ArrowRight, Landmark, Eye, EyeOff } from 'lucide-react';
import { motion } from 'framer-motion';
import { useLanguage } from '../context/LanguageContext';

const Login = () => {
  const { t, error } = useLanguage();
  const { login } = useAuth();
  const { showToast } = useNotifications();
  const navigate = useNavigate();
  const location = useLocation();
  
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [issue, setIssue] = useState(null);

  const from = location.state?.from || '/';

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!email || !password) {
      setIssue({ en: 'Please enter your email and password.', zh: '请输入邮箱和密码。' });
      return;
    }

    if (e.currentTarget.elements.namedItem('email').validity.typeMismatch) {
      setIssue({ en: 'Please enter a valid email address.', zh: '请输入有效的电子邮箱地址。' });
      return;
    }

    setLoading(true);
    setIssue(null);
    try {
      const data = await login(email, password);
      showToast(t('Logged in successfully', '登录成功'), 'success');
      
      // Redirect based on roles
      if (data.role === 'ADMIN') {
        navigate('/admin');
      } else if (data.role === 'STAFF') {
        navigate('/staff');
      } else {
        navigate(from, { replace: true });
      }
    } catch (err) {
      const en = 'Login failed. Please check credentials.';
      const zh = '登录失败，请检查邮箱和密码。';
      setIssue({ cause: err, en, zh });
      showToast(error(err, en, zh), 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="w-full min-h-[80vh] flex items-center justify-center px-6 py-12 bg-luxury-bg">
      <motion.div 
        initial={{ opacity: 0, scale: 0.95 }}
        animate={{ opacity: 1, scale: 1 }}
        transition={{ duration: 0.5 }}
        className="w-full max-w-md p-8 bg-white rounded-3xl border border-gray-100 shadow-xl"
      >
        {/* Header logo */}
        <div className="flex flex-col items-center gap-2 mb-8 text-center">
          <Landmark className="w-10 h-10 text-primary" />
          <h2 className="font-serif text-3xl font-bold text-gray-900 mt-2">{t('Welcome Back', '欢迎回来')}</h2>
          <p className="text-xs text-gray-400">{t('Please sign in to manage your luxury reservations', '请登录以管理您的预订')}</p>
        </div>

        {issue && (
          <motion.div 
            animate={{ x: [-10, 10, -10, 10, 0] }}
            transition={{ duration: 0.4 }}
            className="p-4 mb-6 rounded-2xl bg-red-50 text-red-500 border border-red-100 text-xs text-center font-semibold"
          >
            {error(issue.cause, issue.en, issue.zh)}
          </motion.div>
        )}

        <form noValidate onSubmit={handleSubmit} className="flex flex-col gap-5">
          <div className="flex flex-col gap-1.5">
            <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Email Address', '电子邮箱')}</label>
            <div className="flex items-center gap-3 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
              <Mail className="w-4 h-4 text-gray-400 shrink-0" />
              <input 
                type="email"
                name="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="name@example.com"
                className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400"
              />
            </div>
          </div>

          <div className="flex flex-col gap-1.5">
            <div className="flex justify-between items-center">
              <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Password', '密码')}</label>
              <a href="#" className="text-[10px] font-bold text-primary hover:underline">{t('Forgot password?', '忘记密码？')}</a>
            </div>
            <div className="flex items-center gap-3 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition-all">
              <Lock className="w-4 h-4 text-gray-400 shrink-0" />
              <input 
                type={showPassword ? "text" : "password"} 
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="&bull;&bull;&bull;&bull;&bull;&bull;&bull;&bull;"
                className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none placeholder-gray-400"
              />
              <button
                type="button"
                onClick={() => setShowPassword(!showPassword)}
                aria-label={showPassword ? t('Hide password', '隐藏密码') : t('Show password', '显示密码')}
                className="text-gray-400 hover:text-gray-600 focus:outline-none transition shrink-0"
              >
                {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full py-4 bg-primary hover:bg-primary-dark text-white rounded-xl font-bold text-xs flex items-center justify-center gap-2 transition shadow-md hover:shadow-lg mt-2"
          >
            {loading ? t('Signing In…', '正在登录…') : t('Sign In', '登录')}
            {!loading && <ArrowRight className="w-4 h-4" />}
          </button>
        </form>

        <div className="border-t border-gray-100 mt-8 pt-6 text-center text-xs text-gray-500">
          {t("Don't have a luxury account?", '还没有会员账号？')}{' '}
          <Link to="/register" className="font-bold text-primary hover:underline">{t('Register now', '立即注册')}</Link>
        </div>
      </motion.div>
    </div>
  );
};

export default Login;
