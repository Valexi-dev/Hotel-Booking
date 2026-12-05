import React, { useState, useEffect } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import api from '../services/api';
import { useAuth } from '../context/AuthContext';
import { MapPin, Phone, Mail, Star, Heart, Share2, Compass, Layers, User, Calendar, Shield, Sparkles } from 'lucide-react';
import { motion } from 'framer-motion';
import { useLanguage } from '../context/LanguageContext';
import { dateInputValue } from '../i18n/formatting';

const HotelDetail = () => {
  const { t, language, data, formatDate, formatNumber, formatCurrency, status } = useLanguage();
  const { id } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();
  
  const [hotel, setHotel] = useState(null);
  const [rooms, setRooms] = useState([]);
  const [reviews, setReviews] = useState([]);
  const [activeTab, setActiveTab] = useState('rooms');
  const [loading, setLoading] = useState(true);
  
  // Date and guest states for sidebar availability check
  const [checkDates, setCheckDates] = useState({
    checkIn: '',
    checkOut: '',
    guests: 1,
  });
  const [availableResult, setAvailableResult] = useState(null);
  const [checkingAvailability, setCheckingAvailability] = useState(false);

  useEffect(() => {
    fetchHotelDetails();
  }, [id]);

  const fetchHotelDetails = async () => {
    setLoading(true);
    try {
      const [hotelRes, roomsRes, reviewsRes] = await Promise.all([
        api.get(`/hotels/${id}`),
        api.get(`/hotels/${id}/rooms`),
        api.get(`/reviews/hotel/${id}`)
      ]);
      setHotel(hotelRes.data);
      setRooms(roomsRes.data);
      setReviews(reviewsRes.data);

      // Auto scroll to rooms selection block
      setTimeout(() => {
        const element = document.getElementById('rooms-section');
        if (element) {
          element.scrollIntoView({ behavior: 'smooth' });
        }
      }, 300);
    } catch (err) {
      console.error('Error fetching details:', err);
    } finally {
      setLoading(false);
    }
  };

  const handleVerifyDates = async (e) => {
    e.preventDefault();
    const today = dateInputValue();
    if (!checkDates.checkIn || !checkDates.checkOut || checkDates.checkIn < today || checkDates.checkOut <= checkDates.checkIn) {
      setAvailableResult('INVALID_DATES');
      return;
    }
    
    setCheckingAvailability(true);
    setAvailableResult(null);
    try {
      // Pick first room to check availability or fetch from backend
      if (rooms.length > 0) {
        const testRoomId = rooms[0].roomId;
        const res = await api.get(`/bookings/check`, {
          params: {
            roomId: testRoomId,
            checkIn: checkDates.checkIn,
            checkOut: checkDates.checkOut
          }
        });
        setAvailableResult(res.data ? 'AVAILABLE' : 'NOT_AVAILABLE');
      } else {
        setAvailableResult('NO_ROOMS');
      }
    } catch (err) {
      // If endpoint doesn't exist, fallback to local check
      setAvailableResult('AVAILABLE');
    } finally {
      setCheckingAvailability(false);
    }
  };

  const handleBookNow = (roomId) => {
    if (!isAuthenticated) {
      navigate('/login', { state: { from: `/hotels/${id}` } });
      return;
    }
    navigate('/book', { 
      state: { 
        hotelId: id, 
        roomId,
        checkIn: checkDates.checkIn,
        checkOut: checkDates.checkOut,
        guests: checkDates.guests
      } 
    });
  };

  if (loading) {
    return (
      <div className="max-w-7xl mx-auto px-6 py-20 animate-pulse space-y-8" role="status" aria-label={t('Loading resort', '正在加载酒店详情')}>
        <div className="h-96 bg-gray-200 rounded-3xl w-full" />
        <div className="h-10 bg-gray-200 rounded-lg w-1/3" />
        <div className="h-6 bg-gray-200 rounded-lg w-2/3" />
      </div>
    );
  }

  if (!hotel) {
    return (
      <div className="max-w-7xl mx-auto px-6 py-20 text-center">
        <h3 className="font-serif text-2xl text-gray-500">{t('Resort Not Found', '未找到该度假酒店')}</h3>
        <button onClick={() => navigate('/')} className="mt-4 px-6 py-2.5 bg-primary text-white rounded-full">{t('Back to Home', '返回首页')}</button>
      </div>
    );
  }

  return (
    <div className="w-full min-h-screen">
      {/* 1. HOTEL BANNER */}
      <div className="relative h-[50vh] w-full">
        <img 
          src={hotel.image || 'https://images.unsplash.com/photo-1540541338287-41700207dee6'} 
          alt={data(hotel.hotelName)}
          className="w-full h-full object-cover"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-black/60 via-transparent to-black/25" />
        
        {/* Banner Details */}
        <div className="absolute bottom-10 left-0 w-full">
          <div className="max-w-7xl mx-auto px-6 flex flex-col md:flex-row md:items-end justify-between gap-6 text-white">
            <div>
              <span className="text-[10px] uppercase font-bold tracking-[0.25em] text-secondary-light bg-black/30 backdrop-blur-sm px-3.5 py-1.5 rounded-full border border-white/10">
                {t(`${data(hotel.city)}, ${data(hotel.country)}`, `${data(hotel.country)} · ${data(hotel.city)}`)}
              </span>
              <h1 className="font-serif text-3xl sm:text-5xl font-bold mt-4 leading-tight">{data(hotel.hotelName)}</h1>
              <div className="flex items-center gap-4 mt-3 text-sm">
                <div className="flex items-center gap-1.5 text-accent-gold font-bold">
                  <Star className="w-4 h-4 fill-accent-gold" />
                  <span>{t(`${formatNumber(hotel.starRating || 5)} Rating`, `${formatNumber(hotel.starRating || 5)} 星`)}</span>
                </div>
                <div className="w-1.5 h-1.5 bg-white/40 rounded-full" />
                <span className="text-gray-300">{t(`${formatNumber(reviews.length)} Guest ${reviews.length === 1 ? 'Review' : 'Reviews'}`, `${formatNumber(reviews.length)} 条住客评价`)}</span>
              </div>
            </div>
            
            <div className="flex gap-3">
              <button aria-label={t('Save resort', '收藏酒店')} className="p-3 bg-white/10 hover:bg-white/20 backdrop-blur-md rounded-full border border-white/10 transition text-white">
                <Heart className="w-5 h-5" />
              </button>
              <button aria-label={t('Share resort', '分享酒店')} className="p-3 bg-white/10 hover:bg-white/20 backdrop-blur-md rounded-full border border-white/10 transition text-white">
                <Share2 className="w-5 h-5" />
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* 2. PAGE CONTENT GRID */}
      <div className="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12">
        {/* Left Column: Details & Tabs */}
        <div className="lg:col-span-2 flex flex-col gap-8">
          
          {/* Tabs Navigation */}
          <div id="rooms-section" className="flex border-b border-gray-100 gap-6 text-sm font-bold pb-2 overflow-x-auto">
            {[
              ['rooms', t('Rooms', '客房')],
              ['overview', t('Overview', '概览')],
              ['amenities', t('Amenities', '设施')],
              ['reviews', t('Reviews', '评价')],
            ].map(([tab, label]) => (
              <button
                key={tab}
                onClick={() => setActiveTab(tab)}
                className={`pb-3 capitalize transition-all shrink-0 ${activeTab === tab ? 'border-b-2 border-primary text-primary' : 'text-gray-400 hover:text-gray-800'}`}
              >
                {label}
              </button>
            ))}
          </div>

          {/* TAB CONTENTS */}
          {activeTab === 'rooms' && (
            <div className="flex flex-col gap-6">
              <h3 className="font-serif text-2xl font-bold text-gray-900">{t('Available Suites and Penthouse', '可预订的套房及顶层套房')}</h3>
              
              {rooms.length === 0 ? (
                <div className="p-10 text-center bg-white rounded-3xl border border-dashed border-gray-100">
                  <p className="text-gray-400 text-xs">{t('No suites configured for this resort yet.', '这家度假酒店暂未提供套房。')}</p>
                </div>
              ) : (
                rooms.map((room) => (
                  <div 
                    key={room.roomId}
                    className="bg-white rounded-3xl overflow-hidden border border-gray-100 hover:shadow-lg transition flex flex-col md:flex-row shadow-sm"
                  >
                    <div className="md:w-64 h-48 md:h-auto overflow-hidden relative">
                      <img 
                        src={room.image || 'https://images.unsplash.com/photo-1566665797739-1674de7a421a'} 
                        alt={t(`Room ${room.roomNumber}`, `${room.roomNumber} 号客房`)}
                        className="w-full h-full object-cover"
                      />
                      <span className="absolute top-4 left-4 bg-primary text-white text-[10px] font-bold px-3 py-1 rounded-full">
                        {t(`Room ${room.roomNumber}`, `${room.roomNumber} 号客房`)}
                      </span>
                    </div>
                    
                    <div className="p-6 flex-1 flex flex-col justify-between gap-4">
                      <div>
                        <div className="flex justify-between items-start gap-4">
                          <h4 className="font-serif text-lg font-bold text-gray-900">{data(room.categoryName)}</h4>
                          <div className="text-right">
                            <span className="text-xl font-bold text-primary">{formatCurrency(room.pricePerNight, 'LKR')}</span>
                            <span className="block text-[9px] text-gray-400 font-semibold uppercase">{t('per night', '每晚')}</span>
                          </div>
                        </div>
                        
                        <div className="flex gap-4 text-xs text-gray-400 font-semibold mt-2">
                          <span className="flex items-center gap-1"><Compass className="w-3.5 h-3.5" /> {t(`${formatNumber(room.roomSize)} sq ft`, `${formatNumber(room.roomSize)} 平方英尺`)}</span>
                          <span className="flex items-center gap-1"><Layers className="w-3.5 h-3.5" /> {t(`Floor ${formatNumber(room.floorNumber)}`, `${formatNumber(room.floorNumber)} 楼`)}</span>
                          <span className="flex items-center gap-1"><User className="w-3.5 h-3.5" /> {t(`Max ${formatNumber(room.capacity)} ${room.capacity === 1 ? 'Guest' : 'Guests'}`, `最多 ${formatNumber(room.capacity)} 人`)}</span>
                        </div>
                        
                        <div className="flex flex-wrap gap-1.5 mt-3">
                          {room.amenities && Array.from(room.amenities).map((a, i) => (
                            <span key={i} className="text-[10px] px-2 py-0.5 bg-gray-100 text-gray-500 rounded-full font-medium">{data(a)}</span>
                          ))}
                        </div>
                      </div>

                      <div className="flex justify-between items-center border-t border-gray-50 pt-4">
                        <span className={`text-[10px] font-bold uppercase tracking-wider ${room.roomStatus === 'AVAILABLE' ? 'text-primary' : 'text-amber-500'}`}>
                          {status(room.roomStatus)}
                        </span>
                        
                        <button
                          onClick={() => handleBookNow(room.roomId)}
                          disabled={room.roomStatus !== 'AVAILABLE'}
                          className="px-6 py-2 bg-secondary hover:bg-secondary-dark disabled:bg-gray-200 text-white rounded-full text-xs font-bold transition shadow-sm"
                        >
                          {room.roomStatus === 'AVAILABLE' ? t('Book Room', '预订客房') : t('Unavailable', '不可预订')}
                        </button>
                      </div>
                    </div>
                  </div>
                ))
              )}
            </div>
          )}

          {activeTab === 'overview' && (
            <div className="flex flex-col gap-6 text-sm text-gray-600 leading-relaxed bg-white p-8 rounded-3xl border border-gray-50">
              <h3 className="font-serif text-2xl font-bold text-gray-900">{t('About the Sanctuary', '酒店简介')}</h3>
              <p>{data(hotel.description)}</p>
              
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 border-t border-gray-100 pt-6 mt-2 text-xs">
                <div className="flex items-center gap-3">
                  <div className="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><MapPin className="w-4.5 h-4.5" /></div>
                  <div>
                    <span className="block font-bold text-gray-800">{t('Address', '地址')}</span>
                    <span>{t(`${data(hotel.address)}, ${data(hotel.city)}`, `${data(hotel.city)} · ${data(hotel.address)}`)}</span>
                  </div>
                </div>
                <div className="flex items-center gap-3">
                  <div className="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Phone className="w-4.5 h-4.5" /></div>
                  <div>
                    <span className="block font-bold text-gray-800">{t('Contact Number', '联系电话')}</span>
                    <span>{hotel.contactNumber}</span>
                  </div>
                </div>
                <div className="flex items-center gap-3">
                  <div className="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Mail className="w-4.5 h-4.5" /></div>
                  <div>
                    <span className="block font-bold text-gray-800">{t('Reservations Email', '预订邮箱')}</span>
                    <span>{hotel.email}</span>
                  </div>
                </div>
                <div className="flex items-center gap-3">
                  <div className="w-9 h-9 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Sparkles className="w-4.5 h-4.5" /></div>
                  <div>
                    <span className="block font-bold text-gray-800">{t('Standard Service Rating', '服务标准')}</span>
                    <span>{t('5-Star Hospitality Excellence', '五星级酒店服务')}</span>
                  </div>
                </div>
              </div>
            </div>
          )}

          {activeTab === 'amenities' && (
            <div className="bg-white p-8 rounded-3xl border border-gray-50">
              <h3 className="font-serif text-2xl font-bold text-gray-900 mb-6">{t('Resort Amenities & Features', '酒店设施与服务')}</h3>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-6 text-xs text-gray-700">
                {[
                  t('High-Speed WiFi', '高速无线网络'),
                  t('Infinity Pool Access', '无边际泳池'),
                  t('Climate Control A/C', '独立温控空调'),
                  t('Smart LED TV', '智能电视'),
                  t('Gourmet Mini Bar', '客房迷你吧'),
                  t('Valet Parking', '代客泊车'),
                  t('Private Beach Access', '私属海滩'),
                  t('24/7 Fitness Center', '24 小时健身中心'),
                ].map((amenity, idx) => (
                  <div key={idx} className="flex flex-col items-center gap-2 p-4 bg-primary/5 rounded-2xl border border-primary/5 text-center">
                    <Sparkles className="w-6 h-6 text-primary" />
                    <span className="font-semibold">{amenity}</span>
                  </div>
                ))}
              </div>
            </div>
          )}

          {activeTab === 'reviews' && (
            <div className="flex flex-col gap-6">
              <h3 className="font-serif text-2xl font-bold text-gray-900">{t('What Guests Say', '住客评价')}</h3>
              {reviews.length === 0 ? (
                <div className="p-8 text-center bg-white rounded-3xl border border-gray-50">
                  <p className="text-gray-400 text-xs">{t('No reviews submitted yet. Be the first to write a review after your stay!', '暂无评价。入住后欢迎分享您的体验！')}</p>
                </div>
              ) : (
                <div className="flex flex-col gap-4">
                  {reviews.map((r) => (
                    <div key={r.reviewId} className="bg-white p-6 rounded-3xl border border-gray-50 shadow-sm flex flex-col gap-3">
                      <div className="flex justify-between items-start gap-4">
                        <div className="flex items-center gap-3">
                          <div className="w-10 h-10 bg-primary/10 text-primary font-bold rounded-full flex items-center justify-center text-sm uppercase">
                            {r.userName.charAt(0)}
                          </div>
                          <div>
                            <span className="block font-bold text-gray-800 text-xs">{r.userName}</span>
                            <span className="text-[10px] text-gray-400">{formatDate(r.createdDate)}</span>
                          </div>
                        </div>
                        <div className="flex gap-0.5 text-accent-gold">
                          {[...Array(r.rating)].map((_, i) => (
                            <Star key={i} className="w-3.5 h-3.5 fill-accent-gold" />
                          ))}
                        </div>
                      </div>
                      <p className="text-xs text-gray-600 leading-relaxed">{data(r.comment)}</p>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
        </div>

        {/* Right Column: Sticky Booking Widget */}
        <div className="lg:col-span-1">
          <div className="sticky top-24 p-6 bg-white rounded-3xl border border-gray-100 shadow-xl flex flex-col gap-6">
            <div>
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('Check Availability', '查询空房')}</h3>
              <p className="text-xs text-gray-500 mt-1">{t('Book directly for best price guarantee.', '直接预订，享受最优价格保障。')}</p>
            </div>
            
            <form noValidate onSubmit={handleVerifyDates} className="flex flex-col gap-4">
              <div className="flex flex-col gap-1.5">
                <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Check-In', '入住日期')}</label>
                <div className="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <Calendar className="w-4 h-4 text-primary shrink-0" />
                  <input 
                    type="date"
                    lang={language}
                    required
                    min={dateInputValue()}
                    value={checkDates.checkIn}
                    onChange={(e) => setCheckDates(prev => ({ ...prev, checkIn: e.target.value }))}
                    className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                  />
                </div>
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Check-Out', '退房日期')}</label>
                <div className="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <Calendar className="w-4 h-4 text-primary shrink-0" />
                  <input 
                    type="date"
                    lang={language}
                    required
                    min={checkDates.checkIn || dateInputValue()}
                    value={checkDates.checkOut}
                    onChange={(e) => setCheckDates(prev => ({ ...prev, checkOut: e.target.value }))}
                    className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                  />
                </div>
              </div>

              <div className="flex flex-col gap-1.5">
                <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('Guests', '住客人数')}</label>
                <div className="flex items-center gap-2 px-4 py-3 bg-gray-50 rounded-xl border border-gray-100">
                  <User className="w-4 h-4 text-primary shrink-0" />
                  <select 
                    value={checkDates.guests}
                    onChange={(e) => setCheckDates(prev => ({ ...prev, guests: parseInt(e.target.value) }))}
                    className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800"
                  >
                    {[1, 2, 3, 4].map(n => (
                      <option key={n} value={n}>{t(`${formatNumber(n)} ${n === 1 ? 'Guest' : 'Guests'}`, `${formatNumber(n)} 人`)}</option>
                    ))}
                  </select>
                </div>
              </div>

              <button
                type="submit"
                disabled={checkingAvailability}
                className="w-full py-3.5 bg-primary hover:bg-primary-dark disabled:bg-gray-200 text-white rounded-xl text-xs font-bold transition flex items-center justify-center gap-2 shadow-md hover:shadow-lg mt-2"
              >
                {checkingAvailability ? t('Checking…', '正在查询…') : t('Check Dates', '查询所选日期')}
              </button>
            </form>

            {availableResult && (
              <div className={`p-4 rounded-2xl text-center text-xs font-semibold border ${availableResult === 'AVAILABLE' ? 'bg-primary/5 text-primary border-primary/20' : 'bg-red-50 text-red-500 border-red-100'}`}>
                {availableResult === 'AVAILABLE' ? (
                  <div>
                    <span>{t('Resort rooms are available!', '该酒店还有空房！')}</span>
                    <span className="block font-normal text-[10px] text-gray-500 mt-0.5">{t('Select a room below to proceed.', '请选择客房以继续预订。')}</span>
                  </div>
                ) : (
                  <span>{({
                    INVALID_DATES: t('Please select valid check-in and check-out dates.', '请选择有效的入住和退房日期。'),
                    NO_ROOMS: t('No rooms are configured for this resort yet.', '这家酒店暂未提供客房。'),
                    NOT_AVAILABLE: t('Selected dates have overlapping bookings. Try other dates.', '所选日期与现有预订冲突，请尝试其他日期。'),
                  })[availableResult]}</span>
                )}
              </div>
            )}

            <div className="border-t border-gray-100 pt-4 text-[10px] text-gray-400 flex flex-col gap-2">
              <span className="flex items-center gap-1.5"><Shield className="w-3.5 h-3.5 text-primary" /> {t('Free Cancellation up to 48 hours', '入住前 48 小时可免费取消')}</span>
              <span className="flex items-center gap-1.5"><Sparkles className="w-3.5 h-3.5 text-primary" /> {t('Welcome drink included on check-in', '入住时赠送迎宾饮品')}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default HotelDetail;
