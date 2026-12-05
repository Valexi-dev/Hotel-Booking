import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import api from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useLanguage } from '../context/LanguageContext';
import { useNotifications } from '../context/NotificationContext';
import { Calendar, User, Phone, Clock, Star, X, Download, PenTool, Upload } from 'lucide-react';
import { motion, AnimatePresence } from 'framer-motion';

const CustomerDashboard = () => {
  const { user, updateProfile } = useAuth();
  const { t, formatNumber, formatDate, formatCurrency, status, data, error } = useLanguage();
  const { showToast } = useNotifications();
  const navigate = useNavigate();

  const [bookings, setBookings] = useState([]);
  const [loadingBookings, setLoadingBookings] = useState(true);
  const [activeTab, setActiveTab] = useState('bookings');
  
  // Profile form state
  const [profileForm, setProfileForm] = useState({
    firstName: user?.firstName || '',
    lastName: user?.lastName || '',
    phone: user?.phone || '',
    profileImage: user?.profileImage || '',
  });
  const [updatingProfile, setUpdatingProfile] = useState(false);
  const [uploadingImage, setUploadingImage] = useState(false);

  const handleImageUpload = async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    
    const formData = new FormData();
    formData.append('file', file);
    
    setUploadingImage(true);
    try {
      const res = await api.post('/users/profile-image', formData, {
        headers: {
          'Content-Type': 'multipart/form-data'
        }
      });
      setProfileForm(prev => ({ ...prev, profileImage: res.data.url }));
      showToast(t('Image uploaded successfully! Remember to click Save Changes.', '头像上传成功，请点击「保存修改」。'), 'success');
    } catch (err) {
      showToast(error(err, 'Failed to upload image.', '头像上传失败。'), 'error');
    } finally {
      setUploadingImage(false);
    }
  };

  // Review modal state
  const [selectedBooking, setSelectedBooking] = useState(null);
  const [reviewForm, setReviewForm] = useState({
    rating: 5,
    comment: '',
  });
  const [submittingReview, setSubmittingReview] = useState(false);

  useEffect(() => {
    fetchMyBookings();
  }, []);

  const fetchMyBookings = async () => {
    setLoadingBookings(true);
    try {
      const res = await api.get('/bookings/my');
      setBookings(res.data);
    } catch (err) {
      console.error('Error fetching bookings:', err);
    } finally {
      setLoadingBookings(false);
    }
  };

  const handleProfileSubmit = async (e) => {
    e.preventDefault();
    setUpdatingProfile(true);
    try {
      await updateProfile(profileForm);
      showToast(t('Profile updated successfully!', '个人资料已更新。'), 'success');
    } catch (err) {
      showToast(error(err, 'Failed to update profile.', '个人资料更新失败。'), 'error');
    } finally {
      setUpdatingProfile(false);
    }
  };

  const handleOpenReviewModal = (booking) => {
    setSelectedBooking(booking);
    setReviewForm({ rating: 5, comment: '' });
  };

  const handleReviewSubmit = async (e) => {
    e.preventDefault();
    setSubmittingReview(true);
    try {
      await api.post('/reviews', {
        userId: user.userId,
        hotelId: selectedBooking.hotelId,
        rating: reviewForm.rating,
        comment: reviewForm.comment,
      });
      showToast(t('Review submitted successfully!', '评价已提交。'), 'success');
      setSelectedBooking(null);
    } catch (err) {
      showToast(error(err, 'Failed to submit review.', '评价提交失败。'), 'error');
    } finally {
      setSubmittingReview(false);
    }
  };

  const handleCancelBooking = async (bookingId) => {
    if (!window.confirm(t('Are you sure you want to cancel this reservation?', '确定要取消这笔预订吗？'))) return;
    try {
      await api.put(`/bookings/${bookingId}/cancel`);
      showToast(t('Reservation cancelled successfully.', '预订已取消。'), 'success');
      fetchMyBookings();
    } catch (err) {
      showToast(error(err, 'Failed to cancel reservation.', '取消预订失败。'), 'error');
    }
  };

  return (
    <div className="max-w-7xl mx-auto px-6 py-12 min-h-screen">
      {/* 1. WELCOME HEADER */}
      <div className="flex flex-col md:flex-row items-center justify-between gap-6 mb-12 bg-white p-8 rounded-3xl border border-gray-100 shadow-sm">
        <div className="flex items-center gap-4">
          <div className="w-16 h-16 bg-primary/10 rounded-full flex items-center justify-center overflow-hidden border border-primary/10">
            {user?.profileImage ? (
              <img src={user.profileImage} alt={user.firstName} className="w-full h-full object-cover" />
            ) : (
              <span className="font-serif text-2xl font-bold text-primary uppercase">{user?.firstName.charAt(0)}</span>
            )}
          </div>
          <div>
            <h1 className="font-serif text-2xl sm:text-3xl font-bold text-gray-900">{t('Welcome, ', '欢迎，')}{user?.firstName}</h1>
            <span className="text-xs text-gray-400">{t('Preferred Loyalty Club Member', '尊享会员')}</span>
          </div>
        </div>

        <div className="flex gap-4">
          <button 
            onClick={() => setActiveTab('bookings')}
            className={`px-5 py-2.5 rounded-xl text-xs font-bold transition ${activeTab === 'bookings' ? 'bg-primary text-white' : 'bg-gray-50 text-gray-600 hover:bg-gray-100'}`}
          >
            {t('My Bookings', '我的预订')}
          </button>
          <button 
            onClick={() => setActiveTab('profile')}
            className={`px-5 py-2.5 rounded-xl text-xs font-bold transition ${activeTab === 'profile' ? 'bg-primary text-white' : 'bg-gray-50 text-gray-600 hover:bg-gray-100'}`}
          >
            {t('Edit Profile', '编辑资料')}
          </button>
        </div>
      </div>

      {/* 2. TAB CONTENTS */}
      {activeTab === 'bookings' && (
        <div className="flex flex-col gap-6">
          <div className="flex justify-between items-center">
            <h3 className="font-serif text-2xl font-bold text-gray-900">{t('Your Reservations', '我的预订')}</h3>
            <span className="text-xs text-gray-400 font-semibold">
              {t(`${formatNumber(bookings.length)} ${bookings.length === 1 ? 'reservation' : 'reservations'}`, `共 ${formatNumber(bookings.length)} 笔预订`)}
            </span>
          </div>

          {loadingBookings ? (
            <div className="space-y-4">
              {[1, 2].map(n => (
                <div key={n} className="h-32 bg-white rounded-3xl animate-pulse border border-gray-100" />
              ))}
            </div>
          ) : bookings.length === 0 ? (
            <div className="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
              <Clock className="w-10 h-10 text-gray-300" />
              <h4 className="font-serif text-lg text-gray-500">{t('No Reservations Yet', '暂无预订')}</h4>
              <p className="text-xs text-gray-400">{t('Discover premium hotels and rooms to schedule your getaway.', '探索精选酒店和客房，安排您的下一次旅行。')}</p>
              <button 
                onClick={() => navigate('/')}
                className="mt-2 px-5 py-2 bg-primary text-white rounded-full text-xs font-bold"
              >
                {t('Find Resorts', '查找酒店')}
              </button>
            </div>
          ) : (
            <div className="flex flex-col gap-6">
              {bookings.map((booking) => (
                <div 
                  key={booking.bookingId}
                  className="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between gap-6 shadow-sm"
                >
                  {/* Left segment */}
                  <div className="flex items-start gap-4">
                    <div className="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><Calendar className="w-6 h-6" /></div>
                    <div>
                      <h4 className="font-serif text-lg font-bold text-gray-900">{data(booking.hotelName)}</h4>
                      <span className="text-xs text-gray-400">
                        {t(`Suite ${booking.roomNumber}`, `${booking.roomNumber} 号客房`)} &bull; {formatNumber(booking.guestCount)} {t(booking.guestCount === 1 ? 'Guest' : 'Guests', '位宾客')}
                      </span>
                      <div className="flex gap-4 text-[11px] font-semibold text-gray-500 mt-2">
                        <span>{t('Check-In: ', '入住：')}<span className="text-gray-800">{formatDate(booking.checkInDate)}</span></span>
                        <span>{t('Check-Out: ', '退房：')}<span className="text-gray-800">{formatDate(booking.checkOutDate)}</span></span>
                      </div>
                    </div>
                  </div>

                  {/* Right segment */}
                  <div className="flex flex-col justify-between items-end gap-4 min-w-[150px] text-right self-stretch">
                    <div>
                      <span className="text-lg font-bold text-primary">{formatCurrency(booking.totalAmount, 'LKR')}</span>
                      <span className={`block text-[10px] font-bold uppercase tracking-wider ${booking.bookingStatus === 'CONFIRMED' ? 'text-primary' : booking.bookingStatus === 'COMPLETED' ? 'text-blue-500' : 'text-amber-500'}`}>
                        {status(booking.bookingStatus)}
                      </span>
                    </div>

                    <div className="flex gap-2">
                      {booking.bookingStatus === 'COMPLETED' && (
                        <button
                          onClick={() => handleOpenReviewModal(booking)}
                          className="px-4 py-2 border border-primary text-primary hover:bg-primary/5 rounded-full text-xs font-bold transition flex items-center gap-1.5"
                        >
                          <PenTool className="w-3.5 h-3.5" />
                          <span>{t('Review stay', '评价住宿')}</span>
                        </button>
                      )}
                      
                      {booking.bookingStatus === 'PENDING' && (
                        <button
                          onClick={() => navigate('/book', { state: { roomId: booking.roomId, hotelId: booking.hotelId, checkIn: booking.checkInDate, checkOut: booking.checkOutDate, guests: booking.guestCount } })}
                          className="px-4 py-2 bg-secondary hover:bg-secondary-dark text-white rounded-full text-xs font-bold transition"
                        >
                          {t('Pay Now', '立即付款')}
                        </button>
                      )}

                      {(booking.bookingStatus === 'PENDING' || booking.bookingStatus === 'CONFIRMED') && (
                        <button
                          onClick={() => handleCancelBooking(booking.bookingId)}
                          className="px-4 py-2 border border-red-200 text-red-500 hover:bg-red-50 rounded-full text-xs font-bold transition"
                        >
                          {t('Cancel Booking', '取消预订')}
                        </button>
                      )}

                      <button
                        onClick={() => {
                          showToast(t('Downloading reservation invoice receipt PDF...', '正在下载预订发票 PDF…'), 'info');
                        }}
                        className="p-2 border border-gray-200 hover:bg-gray-50 text-gray-500 rounded-full transition"
                        title={t('Download Invoice', '下载发票')}
                        aria-label={t('Download Invoice', '下载发票')}
                      >
                        <Download className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {activeTab === 'profile' && (
        <div className="max-w-2xl bg-white p-8 rounded-3xl border border-gray-100 shadow-xl">
          <div className="mb-6">
            <h3 className="font-serif text-2xl font-bold text-gray-900">{t('Edit Profile Details', '编辑个人资料')}</h3>
            <p className="text-xs text-gray-400 mt-1">{t('Keep your customer membership credentials up to date.', '在此更新您的会员资料。')}</p>
          </div>

          <form onSubmit={handleProfileSubmit} className="flex flex-col gap-5">
            <div className="grid grid-cols-2 gap-4">
              <div className="flex flex-col gap-1.5">
                <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('First Name', '名')}</label>
                <div className="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
                  <User className="w-4 h-4 text-gray-400 shrink-0" />
                  <input 
                    type="text" 
                    required
                    value={profileForm.firstName}
                    onChange={(e) => setProfileForm(prev => ({ ...prev, firstName: e.target.value }))}
                    className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                  />
                </div>
              </div>
              <div className="flex flex-col gap-1.5">
                <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Last Name', '姓')}</label>
                <div className="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
                  <User className="w-4 h-4 text-gray-400 shrink-0" />
                  <input 
                    type="text" 
                    required
                    value={profileForm.lastName}
                    onChange={(e) => setProfileForm(prev => ({ ...prev, lastName: e.target.value }))}
                    className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                  />
                </div>
              </div>
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Phone Number', '联系电话')}</label>
              <div className="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
                <Phone className="w-4 h-4 text-gray-400 shrink-0" />
                <input 
                  type="tel" 
                  value={profileForm.phone}
                  onChange={(e) => setProfileForm(prev => ({ ...prev, phone: e.target.value }))}
                  className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                />
              </div>
            </div>

            <div className="flex flex-col gap-3">
              <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Choose Profile Avatar', '选择头像')}</label>
              <div className="flex flex-wrap gap-4 items-center">
                {[
                  { id: 'avatar1', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Felix' },
                  { id: 'avatar2', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Aneka' },
                  { id: 'avatar3', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Liliana' },
                  { id: 'avatar4', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Jack' },
                  { id: 'avatar5', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Sophia' },
                  { id: 'avatar6', url: 'https://api.dicebear.com/7.x/fun-emoji/svg?seed=Milo' },
                ].map((avatar, index) => (
                  <button
                    key={avatar.id}
                    type="button"
                    onClick={() => setProfileForm(prev => ({ ...prev, profileImage: avatar.url }))}
                    className={`w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 ${profileForm.profileImage === avatar.url ? 'border-primary scale-110 shadow-md ring-2 ring-primary/20' : 'border-gray-200'}`}
                  >
                    <img src={avatar.url} alt={t(`Avatar ${index + 1}`, `头像 ${index + 1}`)} className="w-full h-full object-cover" />
                  </button>
                ))}

                {/* Upload Custom Image option */}
                <label className="relative w-12 h-12 rounded-full border-2 border-dashed border-gray-300 flex flex-col items-center justify-center cursor-pointer hover:border-primary hover:bg-gray-50 transition-all duration-200 text-gray-400 hover:text-primary" title={t('Upload Custom Photo', '上传头像')}>
                  <Upload className="w-4 h-4" />
                  <input 
                    type="file"
                    accept="image/*"
                    onChange={handleImageUpload}
                    className="hidden"
                  />
                </label>

                {uploadingImage && (
                  <span className="text-[10px] text-gray-400 font-semibold animate-pulse">{t('Uploading...', '正在上传…')}</span>
                )}
              </div>
            </div>

            <button
              type="submit"
              disabled={updatingProfile}
              className="px-6 py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 self-start"
            >
              {updatingProfile ? t('Saving Changes...', '正在保存…') : t('Save Changes', '保存修改')}
            </button>
          </form>
        </div>
      )}

      {/* 3. SUBMIT REVIEW MODAL */}
      <AnimatePresence>
        {selectedBooking && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
            <motion.div
              initial={{ opacity: 0, scale: 0.95 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.95 }}
              className="w-full max-w-md bg-white p-8 rounded-3xl shadow-2xl relative"
            >
              <button 
                onClick={() => setSelectedBooking(null)}
                className="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition"
                aria-label={t('Close Review', '关闭评价窗口')}
              >
                <X className="w-5 h-5" />
              </button>

              <h3 className="font-serif text-2xl font-bold text-gray-900">{t('Review Stay', '评价住宿')}</h3>
              <p className="text-xs text-gray-400 mt-1">{t(`Rate your stay at ${data(selectedBooking.hotelName)}.`, `为您在「${data(selectedBooking.hotelName)}」的住宿体验评分。`)}</p>

              <form onSubmit={handleReviewSubmit} className="flex flex-col gap-5 mt-6">
                {/* Rating selection (stars) */}
                <div className="flex flex-col gap-2 items-center">
                  <span className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Rating', '评分')}</span>
                  <div className="flex gap-2">
                    {[1, 2, 3, 4, 5].map((star) => (
                      <button
                        key={star}
                        type="button"
                        onClick={() => setReviewForm(prev => ({ ...prev, rating: star }))}
                        className="p-1 hover:scale-110 transition"
                        aria-label={t(`${star} ${star === 1 ? 'star' : 'stars'}`, `${star} 星`)}
                      >
                        <Star className={`w-8 h-8 ${reviewForm.rating >= star ? 'fill-accent-gold text-accent-gold' : 'text-gray-200'}`} />
                      </button>
                    ))}
                  </div>
                </div>

                <div className="flex flex-col gap-1.5">
                  <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Review Comment', '评价内容')}</label>
                  <textarea
                    rows="4"
                    required
                    placeholder={t('Tell us about your experience...', '分享您的住宿体验…')}
                    value={reviewForm.comment}
                    onChange={(e) => setReviewForm(prev => ({ ...prev, comment: e.target.value }))}
                    className="w-full p-4 bg-gray-50 border border-gray-100 rounded-2xl text-xs focus:outline-none focus:border-primary resize-none"
                  />
                </div>

                <button
                  type="submit"
                  disabled={submittingReview}
                  className="w-full py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition"
                >
                  {submittingReview ? t('Submitting Review...', '正在提交…') : t('Submit Review', '提交评价')}
                </button>
              </form>
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
};

export default CustomerDashboard;
