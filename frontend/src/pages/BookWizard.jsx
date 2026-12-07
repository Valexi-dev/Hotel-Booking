import React, { useState, useEffect } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import api from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';
import { Calendar, User, Shield, CreditCard, CheckCircle, ArrowRight, ArrowLeft, Landmark, Tag, QrCode } from 'lucide-react';
import { WeChatPayIcon, AlipayIcon, UnionPayIcon } from '../components/PaymentIcons';
import { motion, AnimatePresence } from 'framer-motion';
import { getOptimizedImage } from '../utils/imageOptimized';

const BookWizard = () => {
  const { user } = useAuth();
  const { showToast, fetchNotifications } = useNotifications();
  const { t, tData, hotelField, formatName } = useLanguage();
  const location = useLocation();
  const navigate = useNavigate();

  const steps = [
    t('book.steps.verify'),
    t('book.steps.guest'),
    t('book.steps.promo'),
    t('book.steps.payment'),
    t('book.steps.scan'),
    t('book.steps.confirm'),
  ];

  // Params passed from hotel detail page
  const initialRoomId = location.state?.roomId || '';
  const initialHotelId = location.state?.hotelId || '';
  const initialCheckIn = location.state?.checkIn || '';
  const initialCheckOut = location.state?.checkOut || '';
  const initialGuests = location.state?.guests || 1;

  const [activeStep, setActiveStep] = useState(0);
  const [room, setRoom] = useState(null);
  const [loadingRoom, setLoadingRoom] = useState(true);

  // Form states
  const [checkIn, setCheckIn] = useState(initialCheckIn);
  const [checkOut, setCheckOut] = useState(initialCheckOut);
  const [guestCount, setGuestCount] = useState(initialGuests);
  const [guestNotes, setGuestNotes] = useState('');
  const [promoCode, setPromoCode] = useState('');
  const [discountInfo, setDiscountInfo] = useState(null);

  // Billing states
  const [totalPrice, setTotalPrice] = useState(0);
  const [basePrice, setBasePrice] = useState(0);
  const [days, setDays] = useState(0);

  // Payment states
  const [paymentMethod, setPaymentMethod] = useState('WeChat Pay');
  const [cardInfo, setCardInfo] = useState({
    cardNumber: '',
    cvv: '',
    expiryDate: '',
    nameOnCard: formatName(user?.firstName, user?.lastName),
  });
  const [processingPayment, setProcessingPayment] = useState(false);
  const [confirmedBooking, setConfirmedBooking] = useState(null);

  useEffect(() => {
    if (!initialRoomId) {
      showToast(t('book.selectRoomFirst'), 'info');
      navigate('/');
      return;
    }
    fetchRoomDetails();
  }, [initialRoomId]);

  useEffect(() => {
    calculatePrice();
  }, [checkIn, checkOut, room, discountInfo]);

  const fetchRoomDetails = async () => {
    setLoadingRoom(true);
    try {
      const res = await api.get(`/rooms/${initialRoomId}`);
      setRoom(res.data);
    } catch (err) {
      showToast(t('book.loadRoomError'), 'error');
    } finally {
      setLoadingRoom(false);
    }
  };

  const calculatePrice = () => {
    if (!room || !checkIn || !checkOut) return;
    const start = new Date(checkIn);
    const end = new Date(checkOut);
    const timeDiff = end.getTime() - start.getTime();
    const daysCount = Math.ceil(timeDiff / (1000 * 3600 * 24));

    if (daysCount > 0) {
      setDays(daysCount);
      const base = room.pricePerNight * daysCount;
      setBasePrice(base);

      if (discountInfo) {
        const discountMultiplier = 1 - (discountInfo.discountPercentage / 100);
        setTotalPrice(base * discountMultiplier);
      } else {
        setTotalPrice(base);
      }
    } else {
      setDays(0);
      setBasePrice(0);
      setTotalPrice(0);
    }
  };

  const handleApplyPromo = async (e) => {
    e.preventDefault();
    if (!promoCode) return;
    try {
      const res = await api.get(`/promotions/verify/${promoCode}`);
      setDiscountInfo(res.data);
      showToast(t('book.promoApplied', { pct: res.data.discountPercentage }), 'success');
    } catch (err) {
      showToast(err.response?.data?.message || t('book.promoInvalid'), 'error');
      setDiscountInfo(null);
    }
  };

  const handleNextStep = () => {
    if (activeStep === 0) {
      if (!checkIn || !checkOut || days <= 0) {
        showToast(t('book.verifyDatesError'), 'error');
        return;
      }
    }
    setActiveStep(prev => prev + 1);
  };

  const handlePrevStep = () => {
    setActiveStep(prev => prev - 1);
  };

  const handleProcessPaymentSubmit = async (e) => {
    e.preventDefault();
    setProcessingPayment(true);
    try {
      // 1. Create Booking (PENDING status)
      const bookingRes = await api.post('/bookings', {
        userId: user.userId,
        roomId: room.roomId,
        checkInDate: checkIn,
        checkOutDate: checkOut,
        guestCount,
        promoCode: discountInfo ? promoCode : null,
      });

      const booking = bookingRes.data;

      // 2. Process simulated payment
      const paymentRes = await api.post('/payments', {
        bookingId: booking.bookingId,
        amount: totalPrice,
        paymentMethod: paymentMethod,
        cardNumber: paymentMethod === 'UnionPay' ? cardInfo.cardNumber : 'SIMULATED-QR',
        cvv: paymentMethod === 'UnionPay' ? cardInfo.cvv : '000',
        expiryDate: paymentMethod === 'UnionPay' ? cardInfo.expiryDate : '',
      });

      setConfirmedBooking({
        ...booking,
        transactionId: paymentRes.data.transactionId,
        paymentDate: paymentRes.data.paymentDate,
      });

      showToast(t('book.paymentSuccess'), 'success');
      if (fetchNotifications) {
        fetchNotifications();
      }
      setActiveStep(5);
    } catch (err) {
      showToast(err.response?.data?.message || t('book.transactionFailed'), 'error');
    } finally {
      setProcessingPayment(false);
    }
  };

  const paymentMethods = [
    {
      value: 'WeChat Pay',
      label: t('book.wechatPay'),
      className: 'bg-[#07C160] text-white',
      icon: <WeChatPayIcon className="w-6 h-6" />,
    },
    {
      value: 'Alipay',
      label: t('book.alipay'),
      className: 'bg-[#1677FF] text-white',
      icon: <AlipayIcon className="w-6 h-6" />,
    },
    {
      value: 'UnionPay',
      label: t('book.unionPay'),
      className: 'bg-[#E21836] text-white',
      icon: <UnionPayIcon monochrome className="h-6 w-auto" />,
    },
  ];
  const selectedMethod = paymentMethods.find(m => m.value === paymentMethod) || paymentMethods[0];

  if (loadingRoom) {
    return (
      <div className="max-w-4xl mx-auto px-6 py-20 text-center animate-pulse">
        <div className="h-6 bg-gray-200 rounded w-1/4 mx-auto mb-4" />
        <div className="h-4 bg-gray-200 rounded w-1/2 mx-auto" />
      </div>
    );
  }

  return (
    <div className="max-w-7xl mx-auto px-6 py-12 grid grid-cols-1 lg:grid-cols-3 gap-12 min-h-[80vh]">

      {/* LEFT COLUMN: Progress line & Wizard forms */}
      <div className="lg:col-span-2 flex flex-col gap-8">

        {/* Progress Header */}
        <div className="flex justify-between items-center bg-white p-6 rounded-2xl border border-gray-100 shadow-sm overflow-x-auto gap-4">
          {steps.map((label, idx) => (
            <div key={label} className="flex items-center gap-2 text-xs shrink-0">
              <span className={`w-6 h-6 flex items-center justify-center rounded-full font-bold border ${activeStep >= idx ? 'bg-primary border-primary text-white' : 'border-gray-200 text-gray-400'}`}>
                {idx + 1}
              </span>
              <span className={`font-bold ${activeStep >= idx ? 'text-primary' : 'text-gray-400'}`}>{label}</span>
            </div>
          ))}
        </div>

        {/* Form panel container */}
        <div className="bg-white p-8 rounded-3xl border border-gray-100 shadow-xl flex-1 flex flex-col justify-between min-h-[400px]">
          <AnimatePresence mode="wait">
            <motion.div
              key={activeStep}
              initial={{ opacity: 0, x: 20 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: -20 }}
              transition={{ duration: 0.3 }}
            >
              {/* STEP 0: DATE VERIFICATION */}
              {activeStep === 0 && (
                <div className="flex flex-col gap-6">
                  <div>
                    <h3 className="font-serif text-2xl font-bold text-gray-900">{t('book.step0Title')}</h3>
                    <p className="text-xs text-gray-500 mt-1">{t('book.step0Desc')}</p>
                  </div>
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1.5">
                      <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.checkIn')}</label>
                      <div className="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                        <Calendar className="w-4 h-4 text-primary shrink-0" />
                        <input
                          type="date"
                          required
                          min={new Date().toISOString().split('T')[0]}
                          value={checkIn}
                          onChange={(e) => setCheckIn(e.target.value)}
                          className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                        />
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5">
                      <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.checkOut')}</label>
                      <div className="flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                        <Calendar className="w-4 h-4 text-primary shrink-0" />
                        <input
                          type="date"
                          required
                          min={checkIn || new Date().toISOString().split('T')[0]}
                          value={checkOut}
                          onChange={(e) => setCheckOut(e.target.value)}
                          className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                        />
                      </div>
                    </div>
                  </div>
                </div>
              )}

              {/* STEP 1: GUEST INFO */}
              {activeStep === 1 && (
                <div className="flex flex-col gap-6">
                  <div>
                    <h3 className="font-serif text-2xl font-bold text-gray-900">{t('book.step1Title')}</h3>
                    <p className="text-xs text-gray-500 mt-1">{t('book.step1Desc')}</p>
                  </div>
                  <div className="flex flex-col gap-5">
                    <div className="flex flex-col gap-1.5">
                      <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.guestCount')}</label>
                      <div className="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl">
                        <User className="w-4 h-4 text-primary shrink-0" />
                        <select
                          value={guestCount}
                          onChange={(e) => setGuestCount(parseInt(e.target.value))}
                          className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none text-gray-800"
                        >
                          {[...Array(room.capacity)].map((_, i) => (
                            <option key={i} value={i + 1}>{i + 1} {t(i === 0 ? 'unit.guest' : 'unit.guests')}</option>
                          ))}
                        </select>
                      </div>
                    </div>
                    <div className="flex flex-col gap-1.5">
                      <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.notes')}</label>
                      <textarea
                        rows="4"
                        placeholder={t('book.notesPlaceholder')}
                        value={guestNotes}
                        onChange={(e) => setGuestNotes(e.target.value)}
                        className="w-full p-4 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:border-primary focus:bg-white resize-none"
                      />
                    </div>
                  </div>
                </div>
              )}

              {/* STEP 2: APPLY PROMO CODE */}
              {activeStep === 2 && (
                <div className="flex flex-col gap-6">
                  <div>
                    <h3 className="font-serif text-2xl font-bold text-gray-900">{t('book.step2Title')}</h3>
                    <p className="text-xs text-gray-500 mt-1">{t('book.step2Desc')}</p>
                  </div>
                  <form onSubmit={handleApplyPromo} className="flex gap-4 items-center">
                    <div className="flex-1 flex items-center gap-2.5 px-4 py-3.5 bg-gray-50 border border-gray-100 rounded-xl">
                      <Tag className="w-4 h-4 text-primary shrink-0" />
                      <input
                        type="text"
                        placeholder={t('book.promoPlaceholder')}
                        value={promoCode}
                        onChange={(e) => setPromoCode(e.target.value.toUpperCase())}
                        className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                      />
                    </div>
                    <button type="submit" className="px-6 py-3.5 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold transition">
                      {t('book.apply')}
                    </button>
                  </form>
                  {discountInfo && (
                    <div className="p-4 rounded-xl bg-primary/5 border border-primary/20 text-xs font-bold text-primary flex items-center justify-between">
                      <span>{t('book.promoAppliedTitle', { title: discountInfo.title })}</span>
                      <span>{t('book.off', { pct: discountInfo.discountPercentage })}</span>
                    </div>
                  )}
                </div>
              )}

              {/* STEP 3: PAYMENT METHOD */}
              {activeStep === 3 && (
                <div className="flex flex-col gap-6">
                  <div>
                    <h3 className="font-serif text-2xl font-bold text-gray-900">{t('book.step3Title')}</h3>
                    <p className="text-xs text-gray-500 mt-1">{t('book.step3Desc')}</p>
                  </div>
                  <div className="flex flex-col gap-3">
                    {paymentMethods.map((method) => (
                      <button
                        key={method.value}
                        type="button"
                        onClick={() => setPaymentMethod(method.value)}
                        className={`w-full px-4 py-3.5 rounded-xl flex items-center justify-center gap-2 font-bold text-sm transition ${method.className} ${paymentMethod === method.value ? 'ring-2 ring-offset-2 ring-primary/40' : 'opacity-80 hover:opacity-100'}`}
                      >
                        {method.icon}
                        <span>{method.label}</span>
                      </button>
                    ))}
                  </div>
                </div>
              )}

              {/* STEP 4: COMPLETE PAYMENT */}
              {activeStep === 4 && (
                <form onSubmit={handleProcessPaymentSubmit} className="flex flex-col gap-6">
                  <div>
                    <h3 className="font-serif text-2xl font-bold text-gray-900">{t('book.stepPayTitle')}</h3>
                    <p className="text-xs text-gray-500 mt-1">{t('book.stepPayDesc')}</p>
                  </div>

                  <div className={`px-4 py-3 rounded-xl flex items-center justify-center gap-2 font-bold text-sm ${selectedMethod.className}`}>
                    {selectedMethod.icon}
                    <span>{selectedMethod.label}</span>
                  </div>

                  {paymentMethod === 'UnionPay' ? (
                    <div className="flex flex-col gap-4">
                      <div className="flex flex-col gap-1.5">
                        <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.cardholder')}</label>
                        <input
                          type="text"
                          required
                          value={cardInfo.nameOnCard}
                          onChange={(e) => setCardInfo(prev => ({ ...prev, nameOnCard: e.target.value }))}
                          className="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white"
                        />
                      </div>

                      <div className="flex flex-col gap-1.5">
                        <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.unionPayCard')}</label>
                        <div className="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl">
                          <CreditCard className="w-4 h-4 text-gray-400 shrink-0" />
                          <input
                            type="text"
                            required
                            placeholder="6222 0000 0000 0000"
                            value={cardInfo.cardNumber}
                            onChange={(e) => {
                              let val = e.target.value.replace(/\s+/g, '').replace(/[^0-9]/gi, '');
                              if (val.length > 16) val = val.substring(0, 16);
                              const formatted = val.match(/.{1,4}/g)?.join(' ') || val;
                              setCardInfo(prev => ({ ...prev, cardNumber: formatted }));
                            }}
                            className="w-full bg-transparent border-none text-xs font-semibold focus:outline-none"
                          />
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-4">
                        <div className="flex flex-col gap-1.5">
                          <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.expiry')}</label>
                          <input
                            type="text"
                            required
                            placeholder="MM/YY"
                            value={cardInfo.expiryDate}
                            onChange={(e) => {
                              let val = e.target.value.replace(/\D/g, '');
                              if (val.length > 4) val = val.substring(0, 4);
                              let formatted = val;
                              if (val.length > 2) {
                                formatted = val.substring(0, 2) + '/' + val.substring(2);
                              }
                              setCardInfo(prev => ({ ...prev, expiryDate: formatted }));
                            }}
                            className="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white text-center"
                          />
                        </div>

                        <div className="flex flex-col gap-1.5">
                          <label className="text-[10px] uppercase font-bold tracking-wider text-gray-400">{t('book.cvv')}</label>
                          <input
                            type="password"
                            required
                            placeholder="123"
                            maxLength="3"
                            value={cardInfo.cvv}
                            onChange={(e) => setCardInfo(prev => ({ ...prev, cvv: e.target.value }))}
                            className="px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl text-xs focus:outline-none focus:bg-white text-center"
                          />
                        </div>
                      </div>
                    </div>
                  ) : (
                    <div className={`p-6 rounded-2xl border flex flex-col items-center gap-3 text-center ${paymentMethod === 'WeChat Pay' ? 'bg-emerald-50/60 border-emerald-100' : 'bg-blue-50/60 border-blue-100'}`}>
                      <QrCode className="w-28 h-28 text-gray-800" />
                      <span className="text-xs font-bold text-gray-800">
                        {t('book.scanToPay', { wallet: paymentMethod === 'WeChat Pay' ? t('book.wechatPay') : t('book.alipay') })}
                      </span>
                    </div>
                  )}

                  <button
                    type="submit"
                    disabled={processingPayment}
                    className="w-full py-3.5 bg-secondary hover:bg-secondary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 flex items-center justify-center gap-2"
                  >
                    {processingPayment ? t('book.processing') : t('book.confirmPay', { amount: totalPrice.toFixed(2) })}
                  </button>
                </form>
              )}

              {/* STEP 5: CONFIRMATION INVOICE */}
              {activeStep === 5 && confirmedBooking && (
                <div className="flex flex-col gap-6 items-center text-center">
                  <div className="w-16 h-16 bg-primary/10 rounded-full flex items-center justify-center text-primary"><CheckCircle className="w-10 h-10" /></div>
                  <div>
                    <h3 className="font-serif text-3xl font-bold text-gray-900">{t('book.confirmedTitle')}</h3>
                    <p className="text-xs text-gray-400 mt-1">{t('book.confirmedDesc')}</p>
                  </div>

                  {/* Printable Invoice Container */}
                  <div className="w-full border border-gray-200 rounded-3xl p-6 text-left text-xs bg-gray-50 flex flex-col gap-4 mt-2">
                    <div className="flex justify-between items-center pb-4 border-b border-gray-200">
                      <div>
                        <span className="font-serif font-bold text-gray-800 text-sm">{hotelField(room, 'hotelName')}</span>
                        <span className="block text-[9px] text-gray-400">{t('book.roomNumber', { room: room.roomNumber, category: tData(room.categoryName) })}</span>
                      </div>
                      <div className="text-right">
                        <span className="font-bold text-gray-700">{t('book.receiptRef')}</span>
                        <span className="block font-mono text-[10px] text-gray-500">{confirmedBooking.transactionId}</span>
                      </div>
                    </div>

                    <div className="grid grid-cols-2 gap-4 text-[11px]">
                      <div>
                        <span className="block text-gray-400 font-bold uppercase text-[9px]">{t('book.guestDetails')}</span>
                        <span className="font-semibold">
                          {confirmedBooking.userFirstName
                            ? formatName(confirmedBooking.userFirstName, confirmedBooking.userLastName)
                            : confirmedBooking.userName}
                        </span>
                        <span className="block text-gray-500">{confirmedBooking.userEmail}</span>
                      </div>
                      <div>
                        <span className="block text-gray-400 font-bold uppercase text-[9px]">{t('book.resDates')}</span>
                        <span className="font-semibold">{checkIn} to {checkOut}</span>
                        <span className="block text-gray-500">{t('book.nightsStay', { nights: days })}</span>
                      </div>
                    </div>

                    <div className="border-t border-gray-200 pt-4 flex justify-between items-center text-sm font-bold text-primary">
                      <span>{t('book.totalSettled')}</span>
                      <span>¥{totalPrice.toFixed(2)}</span>
                    </div>
                  </div>

                  <div className="flex gap-4 mt-4 w-full">
                    <button
                      onClick={() => window.print()}
                      className="flex-1 py-3 border border-gray-200 hover:bg-gray-50 text-gray-700 text-xs font-bold rounded-xl transition"
                    >
                      {t('book.print')}
                    </button>
                    <button
                      onClick={() => navigate('/dashboard')}
                      className="flex-1 py-3 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition"
                    >
                      {t('book.goDashboard')}
                    </button>
                  </div>
                </div>
              )}
            </motion.div>
          </AnimatePresence>

          {/* Wizard Action Back/Next Buttons */}
          {activeStep < 5 && (
            <div className="flex justify-between items-center border-t border-gray-50 pt-6 mt-8">
              <button
                onClick={handlePrevStep}
                disabled={activeStep === 0}
                className="px-5 py-2.5 border border-gray-200 disabled:opacity-30 hover:bg-gray-50 text-gray-600 text-xs font-bold rounded-full transition flex items-center gap-1.5"
              >
                <ArrowLeft className="w-3.5 h-3.5" />
                <span>{t('book.back')}</span>
              </button>

              {activeStep < 4 && (
                <button
                  onClick={handleNextStep}
                  className="px-6 py-2.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-full transition flex items-center gap-1.5 shadow-sm"
                >
                  <span>{t('book.continue')}</span>
                  <ArrowRight className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          )}
        </div>
      </div>

      {/* RIGHT COLUMN: Live pricing summary card */}
      <div className="lg:col-span-1">
        <div className="sticky top-24 bg-white border border-gray-100 rounded-3xl p-6 shadow-xl flex flex-col gap-6">
          <h4 className="font-serif text-lg font-bold text-gray-900 border-b border-gray-100 pb-3">{t('book.summary')}</h4>

          {/* Suite Thumbnail Details */}
          <div className="flex gap-3 items-center">
            <img
              {...getOptimizedImage(
                room.image || 'https://images.unsplash.com/photo-1596394516093-501ba68a0ba6?auto=format&fit=crop&w=200&q=75',
                '64px'
              )}
              alt={room.roomNumber}
              loading="lazy"
              decoding="async"
              className="w-16 h-16 object-cover rounded-2xl"
            />
            <div>
              <span className="block font-bold text-gray-800 text-xs leading-snug">{hotelField(room, 'hotelName')}</span>
              <span className="text-[10px] text-gray-400">{t('book.suite', { room: room.roomNumber, category: tData(room.categoryName) })}</span>
            </div>
          </div>

          {/* Pricing parameters calculations */}
          <div className="flex flex-col gap-3 text-xs text-gray-600 border-t border-b border-gray-100 py-4">
            <div className="flex justify-between">
              <span>{t('book.ratePerNight')}</span>
              <span className="font-bold text-gray-800">¥{room.pricePerNight}</span>
            </div>
            <div className="flex justify-between">
              <span>{t('book.stayDuration')}</span>
              <span className="font-bold text-gray-800">{days} {t('unit.nights')}</span>
            </div>
            <div className="flex justify-between">
              <span>{t('book.guestCountLabel')}</span>
              <span className="font-bold text-gray-800">{guestCount} {t(guestCount === 1 ? 'unit.guest' : 'unit.guests')}</span>
            </div>

            {discountInfo && (
              <div className="flex justify-between text-primary font-bold">
                <span>{t('book.discount', { title: discountInfo.title })}</span>
                <span>-{discountInfo.discountPercentage}%</span>
              </div>
            )}
          </div>

          <div className="flex justify-between items-center text-sm font-bold text-primary">
            <span>{t('book.estimated')}</span>
            <span className="text-lg">¥{totalPrice.toFixed(2)}</span>
          </div>

          <div className="p-3 bg-gray-50 rounded-2xl text-[9px] text-gray-400 flex items-center gap-2 border border-gray-100">
            <Shield className="w-4 h-4 text-primary shrink-0" />
            <span>{t('book.security')}</span>
          </div>
        </div>
      </div>

    </div>
  );
};

export default BookWizard;
