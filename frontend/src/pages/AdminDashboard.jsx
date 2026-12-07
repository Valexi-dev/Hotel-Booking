import React, { useState, useEffect } from 'react';
import api from '../services/api';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';
import {
  Building, Bed, User, ShieldCheck, Coins, Tag, Landmark,
  TrendingUp, Star, Plus, Edit, Trash, X, Calendar, Key, AlertCircle
} from 'lucide-react';
import { motion, AnimatePresence } from 'framer-motion';
import {
  ResponsiveContainer, LineChart, Line, XAxis, YAxis, CartesianGrid,
  Tooltip, Legend, PieChart, Pie, Cell
} from 'recharts';
import { getOptimizedImage } from '../utils/imageOptimized';

const COLORS = ['#263D35', '#806645', '#B49A72', '#6B7F73'];

const AdminDashboard = () => {
  const { showToast } = useNotifications();
  const { t, tData, hotelField, formatName } = useLanguage();
  const [activeTab, setActiveTab] = useState('overview');
  const [analytics, setAnalytics] = useState(null);
  const [loadingAnalytics, setLoadingAnalytics] = useState(true);

  // Entities state
  const [hotels, setHotels] = useState([]);
  const [rooms, setRooms] = useState([]);
  const [staff, setStaff] = useState([]);
  const [promos, setPromos] = useState([]);
  const [categories, setCategories] = useState([]);

  // Modals state
  const [showModal, setShowModal] = useState(null); // 'hotel', 'room', 'staff', 'promo'
  const [editEntity, setEditEntity] = useState(null);

  // Form states
  const [hotelLangTab, setHotelLangTab] = useState('zh');
  const [hotelForm, setHotelForm] = useState({ hotelName: '', hotelNameZh: '', description: '', descriptionZh: '', address: '', addressZh: '', city: '', cityZh: '', country: '', countryZh: '', starRating: 5, contactNumber: '', email: '', image: '' });
  const [roomForm, setRoomForm] = useState({ hotelId: '', categoryId: '', roomNumber: '', floorNumber: 1, capacity: 2, pricePerNight: 300, roomSize: 300, image: '', roomStatus: 'AVAILABLE' });
  const [staffForm, setStaffForm] = useState({ firstName: '', lastName: '', email: '', role: '', salary: '', assignedHotelId: '' });
  const [promoForm, setPromoForm] = useState({ title: '', discountPercentage: 10, startDate: '', endDate: '', status: 'ACTIVE' });

  useEffect(() => {
    fetchAnalytics();
    fetchAllEntities();
  }, []);

  const fetchAnalytics = async () => {
    setLoadingAnalytics(true);
    try {
      const res = await api.get('/analytics/dashboard');
      setAnalytics(res.data);
    } catch (err) {
      console.error('Error fetching analytics:', err);
    } finally {
      setLoadingAnalytics(false);
    }
  };

  const fetchAllEntities = async () => {
    try {
      const [hotelsRes, roomsRes, staffRes, promosRes, catRes] = await Promise.all([
        api.get('/hotels'),
        api.get('/rooms'),
        api.get('/staff'),
        api.get('/promotions'),
        api.get('/rooms') // using rooms to get category placeholders, but let's query standard categories
      ]);
      setHotels(hotelsRes.data);
      setRooms(roomsRes.data);
      setStaff(staffRes.data);
      setPromos(promosRes.data);

      // Seed categories list for form selection
      setCategories([
        { categoryId: 1, categoryName: 'Standard Room' },
        { categoryId: 2, categoryName: 'Deluxe Room' },
        { categoryId: 3, categoryName: 'Family Suite' },
        { categoryId: 4, categoryName: 'Executive Suite' },
        { categoryId: 5, categoryName: 'Presidential Penthouse' },
      ]);
    } catch (err) {
      console.error('Error fetching entities:', err);
    }
  };

  // CRUD Submissions
  const handleHotelSubmit = async (e) => {
    e.preventDefault();
    const payload = { ...hotelForm };
    // Base (English) columns are NOT NULL, so fall back to the Chinese values when they are blank.
    ['hotelName', 'description', 'address', 'city', 'country'].forEach((field) => {
      if (!payload[field]) payload[field] = payload[`${field}Zh`] || '';
    });
    try {
      if (editEntity) {
        await api.put(`/hotels/${editEntity.hotelId}`, payload);
        showToast(t('admin.toast.hotelUpdated'), 'success');
      } else {
        await api.post('/hotels', payload);
        showToast(t('admin.toast.hotelCreated'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
      fetchAnalytics();
    } catch (err) {
      showToast(t('admin.toast.failed'), 'error');
    }
  };

  const handleRoomSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/rooms/${editEntity.roomId}`, roomForm);
        showToast(t('admin.toast.roomUpdated'), 'success');
      } else {
        await api.post('/rooms', roomForm);
        showToast(t('admin.toast.roomCreated'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
      fetchAnalytics();
    } catch (err) {
      showToast(t('admin.toast.failed'), 'error');
    }
  };

  const handleStaffSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/staff/${editEntity.staffId}`, staffForm);
        showToast(t('admin.toast.staffUpdated'), 'success');
      } else {
        await api.post('/staff', staffForm);
        showToast(t('admin.toast.staffCreated'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
    } catch (err) {
      showToast(err.response?.data?.message || t('admin.toast.failed'), 'error');
    }
  };

  const handlePromoSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/promotions/${editEntity.promotionId}`, promoForm);
        showToast(t('admin.toast.promoUpdated'), 'success');
      } else {
        await api.post('/promotions', promoForm);
        showToast(t('admin.toast.promoCreated'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
    } catch (err) {
      showToast(t('admin.toast.failed'), 'error');
    }
  };

  // Delete helpers
  const handleDeleteHotel = async (id) => {
    if (!window.confirm(t('admin.confirm.deleteHotel'))) return;
    try {
      await api.delete(`/hotels/${id}`);
      showToast(t('admin.toast.hotelDeleted'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(t('admin.toast.deleteFailed'), 'error');
    }
  };

  const handleDeleteRoom = async (id) => {
    if (!window.confirm(t('admin.confirm.deleteRoom'))) return;
    try {
      await api.delete(`/rooms/${id}`);
      showToast(t('admin.toast.roomDeleted'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(t('admin.toast.deleteFailed'), 'error');
    }
  };

  const handleDeleteStaff = async (id) => {
    if (!window.confirm(t('admin.confirm.deleteStaff'))) return;
    try {
      await api.delete(`/staff/${id}`);
      showToast(t('admin.toast.staffRemoved'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(t('admin.toast.deleteFailed'), 'error');
    }
  };

  const handleDeletePromo = async (id) => {
    if (!window.confirm(t('admin.confirm.deletePromo'))) return;
    try {
      await api.delete(`/promotions/${id}`);
      showToast(t('admin.toast.promoDeleted'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(t('admin.toast.deleteFailed'), 'error');
    }
  };

  // Open modals with pre-fill
  const openHotelModal = (hotel = null) => {
    setEditEntity(hotel);
    setHotelLangTab('zh');
    if (hotel) {
      setHotelForm({
        ...hotel,
        // Prefill Chinese inputs with the stored Chinese values (or the seeded translation).
        hotelNameZh: hotel.hotelNameZh || hotelField(hotel, 'hotelName'),
        descriptionZh: hotel.descriptionZh || hotelField(hotel, 'description'),
        addressZh: hotel.addressZh || hotelField(hotel, 'address'),
        cityZh: hotel.cityZh || hotelField(hotel, 'city'),
        countryZh: hotel.countryZh || hotelField(hotel, 'country'),
      });
    } else {
      setHotelForm({ hotelName: '', hotelNameZh: '', description: '', descriptionZh: '', address: '', addressZh: '', city: '', cityZh: '', country: '', countryZh: '', starRating: 5, contactNumber: '', email: '', image: '' });
    }
    setShowModal('hotel');
  };

  const openRoomModal = (room = null) => {
    setEditEntity(room);
    if (room) {
      setRoomForm({ ...room });
    } else {
      setRoomForm({ hotelId: hotels[0]?.hotelId || '', categoryId: 1, roomNumber: '', floorNumber: 1, capacity: 2, pricePerNight: 300, roomSize: 300, image: '', roomStatus: 'AVAILABLE' });
    }
    setShowModal('room');
  };

  const openStaffModal = (member = null) => {
    setEditEntity(member);
    if (member) {
      setStaffForm({ ...member, assignedHotelId: member.assignedHotelId });
    } else {
      setStaffForm({ firstName: '', lastName: '', email: '', role: '', salary: '', assignedHotelId: hotels[0]?.hotelId || '' });
    }
    setShowModal('staff');
  };

  const openPromoModal = (promo = null) => {
    setEditEntity(promo);
    if (promo) {
      setPromoForm({ ...promo });
    } else {
      setPromoForm({ title: '', discountPercentage: 10, startDate: '', endDate: '', status: 'ACTIVE' });
    }
    setShowModal('promo');
  };

  // Prepare chart data
  const chartData = analytics && Object.keys(analytics.revenueByMonth).map(key => ({
    month: tData(key),
    revenue: analytics.revenueByMonth[key],
  }));

  const pieData = analytics && Object.keys(analytics.occupancyRates).map(key => ({
    name: tData(key),
    value: analytics.occupancyRates[key],
  }));

  const tabs = ['overview', 'hotels', 'rooms', 'staff', 'promotions'];

  return (
    <div className="max-w-7xl mx-auto px-6 pt-3 pb-12 min-h-screen">

      {/* 1. TOP TITLE */}
      <div className="flex flex-col md:flex-row items-center justify-between gap-6 mb-6 bg-white py-5 px-5 rounded-3xl border border-gray-100 shadow-sm">
        <div>
          <h1 className="font-serif text-3xl font-bold text-gray-900">{t('admin.title')}</h1>
          <p className="text-xs text-gray-400 mt-1">{t('admin.subtitle')}</p>
        </div>

        {/* Tab Selector Links */}
        <div className="flex flex-wrap gap-2 text-xs font-bold">
          {tabs.map((tab) => (
            <button
              key={tab}
              onClick={() => setActiveTab(tab)}
              className={`px-4 py-2.5 rounded-xl transition ${activeTab === tab ? 'bg-primary text-white' : 'bg-gray-50 text-gray-600 hover:bg-gray-100'}`}
            >
              {t(`admin.tab.${tab}`)}
            </button>
          ))}
        </div>
      </div>

      {/* 2. OVERVIEW PANEL */}
      {activeTab === 'overview' && (
        <div className="flex flex-col gap-10">
          {loadingAnalytics ? (
            <div className="grid grid-cols-2 md:grid-cols-5 gap-4 animate-pulse">
              {[1, 2, 3, 4, 5].map(n => (
                <div key={n} className="h-28 bg-white rounded-2xl border border-gray-100" />
              ))}
            </div>
          ) : (
            <>
              {/* KPI Cards Grid */}
              <div className="grid grid-cols-2 md:grid-cols-5 gap-6">
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Building className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('admin.kpi.hotels')}</span>
                    <span className="text-xl font-bold text-gray-900">{analytics.totalHotels}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Bed className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('admin.kpi.rooms')}</span>
                    <span className="text-xl font-bold text-gray-900">{analytics.totalRooms}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><User className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('admin.kpi.customers')}</span>
                    <span className="text-xl font-bold text-gray-900">{analytics.totalCustomers}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><ShieldCheck className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('admin.kpi.bookings')}</span>
                    <span className="text-xl font-bold text-gray-900">{analytics.totalBookings}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Coins className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('admin.kpi.revenue')}</span>
                    <span className="text-base lg:text-lg font-bold text-gray-900 whitespace-nowrap">
                      ¥{analytics.totalRevenue.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                    </span>
                  </div>
                </div>
              </div>

              {/* Chart Visualizations */}
              <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
                {/* Revenue Line Chart */}
                <div className="lg:col-span-2 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm">
                  <h3 className="font-serif text-lg font-bold text-gray-800 mb-6 flex items-center gap-2">
                    <TrendingUp className="w-5 h-5 text-primary" />
                    <span>{t('admin.chart.revenue')}</span>
                  </h3>
                  <div className="w-full h-80 text-xs">
                    <ResponsiveContainer width="100%" height="100%">
                      <LineChart data={chartData}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                        <XAxis dataKey="month" />
                        <YAxis />
                        <Tooltip />
                        <Legend />
                        <Line type="monotone" dataKey="revenue" name={t('admin.chart.revenueName')} stroke="#263D35" strokeWidth={3} dot={{ r: 5 }} />
                      </LineChart>
                    </ResponsiveContainer>
                  </div>
                </div>

                {/* Occupancy Donut Chart */}
                <div className="lg:col-span-1 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm flex flex-col justify-between">
                  <h3 className="font-serif text-lg font-bold text-gray-800 mb-4 flex items-center gap-2">
                    <Bed className="w-5 h-5 text-primary" />
                    <span>{t('admin.chart.occupancy')}</span>
                  </h3>
                  <div className="w-full h-64 text-xs">
                    <ResponsiveContainer width="100%" height="100%">
                      <PieChart>
                        <Pie
                          data={pieData}
                          innerRadius={60}
                          outerRadius={80}
                          paddingAngle={5}
                          dataKey="value"
                        >
                          {pieData.map((entry, index) => (
                            <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
                          ))}
                        </Pie>
                        <Tooltip />
                        <Legend />
                      </PieChart>
                    </ResponsiveContainer>
                  </div>
                </div>
              </div>
            </>
          )}
        </div>
      )}

      {/* 3. HOTELS MANAGEMENT */}
      {activeTab === 'hotels' && (
        <div className="flex flex-col gap-6">
          <div className="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
            <div>
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('admin.hotels.title')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('admin.hotels.desc')}</p>
            </div>
            <button
              onClick={() => openHotelModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('admin.hotels.add')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('admin.hotels.name')}</th>
                  <th className="p-4">{t('admin.hotels.location')}</th>
                  <th className="p-4">{t('admin.hotels.rating')}</th>
                  <th className="p-4">{t('admin.hotels.contact')}</th>
                  <th className="p-4 text-right">{t('admin.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {hotels.map((h) => (
                  <tr key={h.hotelId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800 flex items-center gap-3">
                      <img {...getOptimizedImage(h.image, '40px')} alt={h.hotelName} loading="lazy" decoding="async" className="w-10 h-10 object-cover rounded-xl" />
                      <span>{hotelField(h, 'hotelName')}</span>
                    </td>
                    <td className="p-4 text-gray-500">{hotelField(h, 'city')}, {hotelField(h, 'country')}</td>
                    <td className="p-4 font-bold text-accent-gold flex items-center gap-1"><Star className="w-3.5 h-3.5 fill-accent-gold" /> {h.starRating}</td>
                    <td className="p-4 text-gray-500">{h.contactNumber}</td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button onClick={() => openHotelModal(h)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button onClick={() => handleDeleteHotel(h.hotelId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* 4. ROOMS MANAGEMENT */}
      {activeTab === 'rooms' && (
        <div className="flex flex-col gap-6">
          <div className="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
            <div>
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('admin.rooms.title')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('admin.rooms.desc')}</p>
            </div>
            <button
              onClick={() => openRoomModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('admin.rooms.add')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('admin.rooms.suite')}</th>
                  <th className="p-4">{t('admin.rooms.branch')}</th>
                  <th className="p-4">{t('admin.rooms.category')}</th>
                  <th className="p-4">{t('admin.rooms.price')}</th>
                  <th className="p-4">{t('admin.rooms.status')}</th>
                  <th className="p-4 text-right">{t('admin.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {rooms.map((r) => (
                  <tr key={r.roomId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800">{t('admin.rooms.suiteLabel', { room: r.roomNumber })}</td>
                    <td className="p-4 text-gray-500">{tData(r.hotelName)}</td>
                    <td className="p-4 text-gray-500">{tData(r.categoryName)}</td>
                    <td className="p-4 font-bold text-primary">¥{r.pricePerNight}</td>
                    <td className="p-4">
                      <span className={`px-2 py-0.5 rounded-full text-[9px] font-bold ${r.roomStatus === 'AVAILABLE' ? 'bg-primary/10 text-primary' : 'bg-amber-100 text-amber-600'}`}>
                        {tData(r.roomStatus)}
                      </span>
                    </td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button onClick={() => openRoomModal(r)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button onClick={() => handleDeleteRoom(r.roomId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* 5. STAFF REGISTRY */}
      {activeTab === 'staff' && (
        <div className="flex flex-col gap-6">
          <div className="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
            <div>
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('admin.staff.title')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('admin.staff.desc')}</p>
            </div>
            <button
              onClick={() => openStaffModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('admin.staff.add')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('admin.staff.employee')}</th>
                  <th className="p-4">{t('admin.staff.email')}</th>
                  <th className="p-4">{t('admin.staff.role')}</th>
                  <th className="p-4">{t('admin.staff.location')}</th>
                  <th className="p-4">{t('admin.staff.salary')}</th>
                  <th className="p-4 text-right">{t('admin.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {staff.map((s) => (
                  <tr key={s.staffId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800">{formatName(s.firstName, s.lastName)}</td>
                    <td className="p-4 text-gray-500">{s.email}</td>
                    <td className="p-4 text-gray-500">{tData(s.role)}</td>
                    <td className="p-4 text-gray-500">{tData(s.assignedHotelName)}</td>
                    <td className="p-4 font-semibold text-gray-700">¥{s.salary}</td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button onClick={() => openStaffModal(s)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button onClick={() => handleDeleteStaff(s.staffId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* 6. PROMOTIONS CONFIG */}
      {activeTab === 'promotions' && (
        <div className="flex flex-col gap-6">
          <div className="flex justify-between items-center bg-white p-5 rounded-2xl border border-gray-100 shadow-sm">
            <div>
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('admin.promos.title')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('admin.promos.desc')}</p>
            </div>
            <button
              onClick={() => openPromoModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('admin.promos.add')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('admin.promos.code')}</th>
                  <th className="p-4">{t('admin.promos.discount')}</th>
                  <th className="p-4">{t('admin.promos.from')}</th>
                  <th className="p-4">{t('admin.promos.to')}</th>
                  <th className="p-4">{t('admin.promos.status')}</th>
                  <th className="p-4 text-right">{t('admin.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {promos.map((p) => (
                  <tr key={p.promotionId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-mono font-bold text-primary flex items-center gap-2"><Tag className="w-3.5 h-3.5" /> {p.title}</td>
                    <td className="p-4 font-bold text-gray-800">{p.discountPercentage}%</td>
                    <td className="p-4 text-gray-500">{p.startDate}</td>
                    <td className="p-4 text-gray-500">{p.endDate}</td>
                    <td className="p-4">
                      <span className={`px-2 py-0.5 rounded-full text-[9px] font-bold ${p.status === 'ACTIVE' ? 'bg-primary/10 text-primary' : 'bg-red-50 text-red-500'}`}>
                        {tData(p.status)}
                      </span>
                    </td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button onClick={() => openPromoModal(p)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button onClick={() => handleDeletePromo(p.promotionId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* ==================== POPUP MODALS OVERLAYS ==================== */}
      <AnimatePresence>
        {showModal && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
            <motion.div
              initial={{ opacity: 0, scale: 0.95 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.95 }}
              className="w-full max-w-lg bg-white p-8 rounded-3xl shadow-2xl relative max-h-[85vh] overflow-y-auto text-xs"
            >
              <button onClick={() => setShowModal(null)} className="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
                <X className="w-5 h-5" />
              </button>

              <h3 className="font-serif text-2xl font-bold text-gray-900 mb-6">
                {editEntity ? t('admin.form.edit') : t('admin.form.add')} {t(`admin.entity.${showModal}`)}
              </h3>

              {/* HOTEL MODAL FORM */}
              {showModal === 'hotel' && (
                <form onSubmit={handleHotelSubmit} className="flex flex-col gap-4">
                  {/* Language tabs: Chinese is the primary page, English is auxiliary */}
                  <div className="flex gap-2 p-1 bg-gray-50 rounded-xl">
                    <button
                      type="button"
                      onClick={() => setHotelLangTab('zh')}
                      className={`flex-1 py-2 rounded-lg font-bold transition ${hotelLangTab === 'zh' ? 'bg-primary text-white shadow' : 'text-gray-500 hover:bg-gray-100'}`}
                    >
                      中文
                    </button>
                    <button
                      type="button"
                      onClick={() => setHotelLangTab('en')}
                      className={`flex-1 py-2 rounded-lg font-bold transition ${hotelLangTab === 'en' ? 'bg-primary text-white shadow' : 'text-gray-500 hover:bg-gray-100'}`}
                    >
                      English
                    </button>
                  </div>

                  {hotelLangTab === 'zh' ? (
                    <>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">酒店名称</label>
                        <input type="text" required value={hotelForm.hotelNameZh || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, hotelNameZh: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                      </div>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">描述</label>
                        <textarea rows="3" value={hotelForm.descriptionZh || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, descriptionZh: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl resize-none" />
                      </div>
                      <div className="grid grid-cols-2 gap-4">
                        <div className="flex flex-col gap-1">
                          <label className="text-[9px] uppercase font-bold text-gray-400">城市</label>
                          <input type="text" required value={hotelForm.cityZh || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, cityZh: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                        </div>
                        <div className="flex flex-col gap-1">
                          <label className="text-[9px] uppercase font-bold text-gray-400">国家/地区</label>
                          <input type="text" required value={hotelForm.countryZh || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, countryZh: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                        </div>
                      </div>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">街道地址</label>
                        <input type="text" required value={hotelForm.addressZh || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, addressZh: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                      </div>
                    </>
                  ) : (
                    <>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">Hotel Name</label>
                        <input type="text" value={hotelForm.hotelName || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, hotelName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                      </div>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">Description</label>
                        <textarea rows="3" value={hotelForm.description || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, description: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl resize-none" />
                      </div>
                      <div className="grid grid-cols-2 gap-4">
                        <div className="flex flex-col gap-1">
                          <label className="text-[9px] uppercase font-bold text-gray-400">City</label>
                          <input type="text" value={hotelForm.city || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, city: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                        </div>
                        <div className="flex flex-col gap-1">
                          <label className="text-[9px] uppercase font-bold text-gray-400">Country</label>
                          <input type="text" value={hotelForm.country || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, country: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                        </div>
                      </div>
                      <div className="flex flex-col gap-1">
                        <label className="text-[9px] uppercase font-bold text-gray-400">Street Address</label>
                        <input type="text" value={hotelForm.address || ''} onChange={(e) => setHotelForm(prev => ({ ...prev, address: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                      </div>
                    </>
                  )}
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.starRating')}</label>
                      <input type="number" step="0.1" max="5" min="1" value={hotelForm.starRating} onChange={(e) => setHotelForm(prev => ({ ...prev, starRating: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.phone')}</label>
                      <input type="text" value={hotelForm.contactNumber} onChange={(e) => setHotelForm(prev => ({ ...prev, contactNumber: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.email')}</label>
                    <input type="email" value={hotelForm.email} onChange={(e) => setHotelForm(prev => ({ ...prev, email: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.image')}</label>
                    <input type="text" value={hotelForm.image} onChange={(e) => setHotelForm(prev => ({ ...prev, image: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('admin.form.saveHotel')}</button>
                </form>
              )}

              {/* ROOM MODAL FORM */}
              {showModal === 'room' && (
                <form onSubmit={handleRoomSubmit} className="flex flex-col gap-4">
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.branch')}</label>
                    <select required value={roomForm.hotelId} onChange={(e) => setRoomForm(prev => ({ ...prev, hotelId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {hotels.map(h => <option key={h.hotelId} value={h.hotelId}>{hotelField(h, 'hotelName')}</option>)}
                    </select>
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.suiteNumber')}</label>
                      <input type="text" required value={roomForm.roomNumber} onChange={(e) => setRoomForm(prev => ({ ...prev, roomNumber: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.floor')}</label>
                      <input type="number" required value={roomForm.floorNumber} onChange={(e) => setRoomForm(prev => ({ ...prev, floorNumber: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.category')}</label>
                    <select required value={roomForm.categoryId} onChange={(e) => setRoomForm(prev => ({ ...prev, categoryId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {categories.map(c => <option key={c.categoryId} value={c.categoryId}>{tData(c.categoryName)}</option>)}
                    </select>
                  </div>
                  <div className="grid grid-cols-3 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.price')}</label>
                      <input type="number" required value={roomForm.pricePerNight} onChange={(e) => setRoomForm(prev => ({ ...prev, pricePerNight: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.capacity')}</label>
                      <input type="number" required value={roomForm.capacity} onChange={(e) => setRoomForm(prev => ({ ...prev, capacity: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.size')}</label>
                      <input type="number" required value={roomForm.roomSize} onChange={(e) => setRoomForm(prev => ({ ...prev, roomSize: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.roomStatus')}</label>
                    <select required value={roomForm.roomStatus} onChange={(e) => setRoomForm(prev => ({ ...prev, roomStatus: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      <option value="AVAILABLE">{tData('AVAILABLE')}</option>
                      <option value="BOOKED">{tData('BOOKED')}</option>
                      <option value="MAINTENANCE">{tData('MAINTENANCE')}</option>
                    </select>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.imageUrl')}</label>
                    <input type="text" value={roomForm.image} onChange={(e) => setRoomForm(prev => ({ ...prev, image: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('admin.form.saveRoom')}</button>
                </form>
              )}

              {/* STAFF MODAL FORM */}
              {showModal === 'staff' && (
                <form onSubmit={handleStaffSubmit} className="flex flex-col gap-4">
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.firstName')}</label>
                      <input type="text" required value={staffForm.firstName} onChange={(e) => setStaffForm(prev => ({ ...prev, firstName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.lastName')}</label>
                      <input type="text" required value={staffForm.lastName} onChange={(e) => setStaffForm(prev => ({ ...prev, lastName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.email')}</label>
                    <input type="email" required value={staffForm.email} onChange={(e) => setStaffForm(prev => ({ ...prev, email: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.role')}</label>
                    <select
                      required
                      value={staffForm.role}
                      onChange={(e) => setStaffForm(prev => ({ ...prev, role: e.target.value }))}
                      className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-xs font-semibold focus:outline-none"
                    >
                      <option value="">{t('admin.form.selectRole')}</option>
                      <option value="Receptionist">{tData('Receptionist')}</option>
                      <option value="Housekeeper">{tData('Housekeeper')}</option>
                      <option value="Chef">{tData('Chef')}</option>
                      <option value="Security">{tData('Security')}</option>
                    </select>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.salary')}</label>
                    <input type="number" required value={staffForm.salary} onChange={(e) => setStaffForm(prev => ({ ...prev, salary: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.assignedHotel')}</label>
                    <select required value={staffForm.assignedHotelId} onChange={(e) => setStaffForm(prev => ({ ...prev, assignedHotelId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {hotels.map(h => <option key={h.hotelId} value={h.hotelId}>{hotelField(h, 'hotelName')}</option>)}
                    </select>
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('admin.form.saveStaff')}</button>
                </form>
              )}

              {/* PROMO MODAL FORM */}
              {showModal === 'promo' && (
                <form onSubmit={handlePromoSubmit} className="flex flex-col gap-4">
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.couponTitle')}</label>
                    <input type="text" required placeholder={t('admin.form.couponPlaceholder')} value={promoForm.title} onChange={(e) => setPromoForm(prev => ({ ...prev, title: e.target.value.toUpperCase() }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl font-mono text-center font-bold text-primary" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.discountPct')}</label>
                    <input type="number" required value={promoForm.discountPercentage} onChange={(e) => setPromoForm(prev => ({ ...prev, discountPercentage: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.validFrom')}</label>
                      <input type="date" required value={promoForm.startDate} onChange={(e) => setPromoForm(prev => ({ ...prev, startDate: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.validTo')}</label>
                      <input type="date" required value={promoForm.endDate} onChange={(e) => setPromoForm(prev => ({ ...prev, endDate: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('admin.form.status')}</label>
                    <select required value={promoForm.status} onChange={(e) => setPromoForm(prev => ({ ...prev, status: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      <option value="ACTIVE">{tData('ACTIVE')}</option>
                      <option value="EXPIRED">{tData('EXPIRED')}</option>
                    </select>
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('admin.form.savePromo')}</button>
                </form>
              )}

            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
};

export default AdminDashboard;
