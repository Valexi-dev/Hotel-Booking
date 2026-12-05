import React, { useState, useEffect } from 'react';
import api from '../services/api';
import { useNotifications } from '../context/NotificationContext';
import { useLanguage } from '../context/LanguageContext';
import { 
  Building, Bed, User, ShieldCheck, Coins, Tag,
  TrendingUp, Star, Plus, Edit, Trash, X
} from 'lucide-react';
import { motion, AnimatePresence } from 'framer-motion';
import { 
  ResponsiveContainer, LineChart, Line, XAxis, YAxis, CartesianGrid, 
  Tooltip, Legend, PieChart, Pie, Cell 
} from 'recharts';

const COLORS = ['#0F6E5C', '#C2703D', '#D4AF37', '#9A5328'];
const TABS = {
  overview: ['Overview', '概览'],
  hotels: ['Hotels', '酒店'],
  rooms: ['Rooms', '客房'],
  staff: ['Staff', '员工'],
  promotions: ['Promotions', '优惠活动'],
};
const MODAL_TITLES = {
  hotel: { add: ['Add Hotel', '添加酒店'], edit: ['Edit Hotel', '编辑酒店'] },
  room: { add: ['Add Suite', '添加客房'], edit: ['Edit Suite', '编辑客房'] },
  staff: { add: ['Add Staff', '添加员工'], edit: ['Edit Staff', '编辑员工'] },
  promo: { add: ['Add Coupon', '添加优惠券'], edit: ['Edit Coupon', '编辑优惠券'] },
};
const STAFF_ROLES = {
  Receptionist: '前台接待',
  Housekeeper: '客房服务员',
  Chef: '厨师',
  Security: '安保人员',
};
const MONTHS = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
];

const AdminDashboard = () => {
  const { showToast } = useNotifications();
  const { t, language, formatDate, formatNumber, formatCurrency, status, data, error } = useLanguage();
  const [activeTab, setActiveTab] = useState('overview');
  const [analytics, setAnalytics] = useState(null);
  const [loadingAnalytics, setLoadingAnalytics] = useState(true);

  // Entities state
  const [hotels, setHotels] = useState([]);
  const [rooms, setRooms] = useState([]);
  const [staff, setStaff] = useState([]);
  const [promos, setPromos] = useState([]);
  const [categories, setCategories] = useState([]);
  const [loadingEntities, setLoadingEntities] = useState(true);

  // Modals state
  const [showModal, setShowModal] = useState(null); // 'hotel', 'room', 'staff', 'promo'
  const [editEntity, setEditEntity] = useState(null);

  // Form states
  const [hotelForm, setHotelForm] = useState({ hotelName: '', description: '', address: '', city: '', country: '', starRating: 5, contactNumber: '', email: '', image: '' });
  const [roomForm, setRoomForm] = useState({ hotelId: '', categoryId: '', roomNumber: '', floorNumber: 1, capacity: 2, pricePerNight: 12000, roomSize: 300, image: '', roomStatus: 'AVAILABLE' });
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
    } finally {
      setLoadingEntities(false);
    }
  };

  // CRUD Submissions
  const handleHotelSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/hotels/${editEntity.hotelId}`, hotelForm);
        showToast(t('Hotel updated successfully!', '酒店已更新。'), 'success');
      } else {
        await api.post('/hotels', hotelForm);
        showToast(t('Hotel created successfully!', '酒店已添加。'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
      fetchAnalytics();
    } catch (err) {
      showToast(error(err, 'Could not save the hotel.', '无法保存酒店。'), 'error');
    }
  };

  const handleRoomSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/rooms/${editEntity.roomId}`, roomForm);
        showToast(t('Room updated successfully!', '客房已更新。'), 'success');
      } else {
        await api.post('/rooms', roomForm);
        showToast(t('Room created successfully!', '客房已添加。'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
      fetchAnalytics();
    } catch (err) {
      showToast(error(err, 'Could not save the room.', '无法保存客房。'), 'error');
    }
  };

  const handleStaffSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/staff/${editEntity.staffId}`, staffForm);
        showToast(t('Staff member updated successfully!', '员工资料已更新。'), 'success');
      } else {
        await api.post('/staff', staffForm);
        showToast(t('Staff member created successfully!', '员工已添加。'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not save the staff member.', '无法保存员工资料。'), 'error');
    }
  };

  const handlePromoSubmit = async (e) => {
    e.preventDefault();
    try {
      if (editEntity) {
        await api.put(`/promotions/${editEntity.promotionId}`, promoForm);
        showToast(t('Promotion updated successfully!', '优惠活动已更新。'), 'success');
      } else {
        await api.post('/promotions', promoForm);
        showToast(t('Promotion created successfully!', '优惠活动已添加。'), 'success');
      }
      setShowModal(null);
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not save the coupon.', '无法保存优惠券。'), 'error');
    }
  };

  // Delete helpers
  const handleDeleteHotel = async (id) => {
    if (!window.confirm(t('Are you sure you want to delete this hotel?', '确定删除这家酒店吗？'))) return;
    try {
      await api.delete(`/hotels/${id}`);
      showToast(t('Hotel deleted.', '酒店已删除。'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not delete the hotel.', '无法删除酒店。'), 'error');
    }
  };

  const handleDeleteRoom = async (id) => {
    if (!window.confirm(t('Are you sure you want to delete this room?', '确定删除这间客房吗？'))) return;
    try {
      await api.delete(`/rooms/${id}`);
      showToast(t('Room deleted.', '客房已删除。'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not delete the room.', '无法删除客房。'), 'error');
    }
  };

  const handleDeleteStaff = async (id) => {
    if (!window.confirm(t('Are you sure you want to remove this staff member?', '确定移除这名员工吗？'))) return;
    try {
      await api.delete(`/staff/${id}`);
      showToast(t('Staff member removed.', '员工已移除。'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not remove the staff member.', '无法移除员工。'), 'error');
    }
  };

  const handleDeletePromo = async (id) => {
    if (!window.confirm(t('Are you sure you want to expire/delete this promo?', '确定将此优惠活动设为过期或删除吗？'))) return;
    try {
      await api.delete(`/promotions/${id}`);
      showToast(t('Promotion expired/deleted.', '优惠活动已设为过期或已删除。'), 'success');
      fetchAllEntities();
    } catch (err) {
      showToast(error(err, 'Could not delete the coupon.', '无法删除优惠券。'), 'error');
    }
  };

  // Open modals with pre-fill
  const openHotelModal = (hotel = null) => {
    setEditEntity(hotel);
    if (hotel) {
      setHotelForm({ ...hotel });
    } else {
      setHotelForm({ hotelName: '', description: '', address: '', city: '', country: '', starRating: 5, contactNumber: '', email: '', image: '' });
    }
    setShowModal('hotel');
  };

  const openRoomModal = (room = null) => {
    setEditEntity(room);
    if (room) {
      setRoomForm({ ...room });
    } else {
      setRoomForm({ hotelId: hotels[0]?.hotelId || '', categoryId: 1, roomNumber: '', floorNumber: 1, capacity: 2, pricePerNight: 12000, roomSize: 300, image: '', roomStatus: 'AVAILABLE' });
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

  const formatRupees = (amount) => formatCurrency(amount, 'LKR', { currencyDisplay: 'code' });
  const staffRole = (role) => Object.hasOwn(STAFF_ROLES, role) ? t(role, STAFF_ROLES[role]) : role;
  const formatMonth = (month) => {
    const normalized = month.toLowerCase();
    const index = MONTHS.findIndex((name) => {
      const lower = name.toLowerCase();
      return normalized === lower || normalized === lower.slice(0, 3);
    });
    if (index < 0) return month;
    const date = `2000-${String(index + 1).padStart(2, '0')}-01`;
    return formatDate(date, { month: 'short' });
  };

  const chartData = analytics && Object.entries(analytics.revenueByMonth).map(([month, revenue]) => ({
    month,
    revenue,
  }));

  const pieData = analytics && Object.entries(analytics.occupancyRates).map(([code, value]) => ({
    code,
    name: status(code),
    value,
  }));
  const revenueLabel = t('Revenue (LKR)', '营收（斯里兰卡卢比）');

  return (
    <div className="max-w-7xl mx-auto px-6 pt-3 pb-12 min-h-screen">
      
      {/* 1. TOP TITLE */}
      <div className="flex flex-col md:flex-row items-center justify-between gap-6 mb-6 bg-white py-5 px-5 rounded-3xl border border-gray-100 shadow-sm">
        <div>
          <h1 className="font-serif text-3xl font-bold text-gray-900">{t('Administrator Console', '管理控制台')}</h1>
          <p className="text-xs text-gray-400 mt-1">{t('Review live hotel statistics, modify resort rooms, active coupons, and staff registries.', '查看酒店运营统计，管理客房、优惠券和员工档案。')}</p>
        </div>

        {/* Tab Selector Links */}
        <div className="flex flex-wrap gap-2 text-xs font-bold">
          {Object.entries(TABS).map(([tab, label]) => (
            <button
              key={tab}
              onClick={() => setActiveTab(tab)}
              className={`px-4 py-2.5 rounded-xl transition capitalize ${activeTab === tab ? 'bg-primary text-white' : 'bg-gray-50 text-gray-600 hover:bg-gray-100'}`}
            >
              {t(...label)}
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
          ) : !analytics ? (
            <p role="status" className="rounded-2xl border border-gray-100 bg-white p-6 text-sm text-gray-500">
              {t('Dashboard statistics are unavailable.', '暂时无法加载运营统计。')}
            </p>
          ) : (
            <>
              {/* KPI Cards Grid */}
              <div className="grid grid-cols-2 md:grid-cols-5 gap-6">
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Building className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('Total Hotels', '酒店总数')}</span>
                    <span className="text-xl font-bold text-gray-900">{formatNumber(analytics.totalHotels)}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Bed className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('Total Rooms', '客房总数')}</span>
                    <span className="text-xl font-bold text-gray-900">{formatNumber(analytics.totalRooms)}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><User className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('Customers', '客户数')}</span>
                    <span className="text-xl font-bold text-gray-900">{formatNumber(analytics.totalCustomers)}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><ShieldCheck className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('Reservations', '预订数')}</span>
                    <span className="text-xl font-bold text-gray-900">{formatNumber(analytics.totalBookings)}</span>
                  </div>
                </div>
                <div className="bg-white p-5 rounded-2xl border border-gray-100 shadow-sm flex items-center gap-4">
                  <div className="w-10 h-10 bg-primary/10 rounded-xl flex items-center justify-center text-primary"><Coins className="w-5 h-5" /></div>
                  <div>
                    <span className="block text-[10px] uppercase font-bold text-gray-400">{t('Gross Revenue', '总营收')}</span>
                    <span className="text-base lg:text-lg font-bold text-gray-900 whitespace-nowrap">
                      {formatRupees(analytics.totalRevenue)}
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
                    <span>{t('Revenue Trend (Last 6 Months)', '近 6 个月营收趋势')}</span>
                  </h3>
                  <div className="w-full h-80 text-xs">
                    <ResponsiveContainer width="100%" height="100%">
                      <LineChart data={chartData}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#f0f0f0" />
                        <XAxis dataKey="month" tickFormatter={formatMonth} />
                        <YAxis tickFormatter={(value) => formatNumber(value)} />
                        <Tooltip labelFormatter={formatMonth} formatter={(value) => [formatRupees(value), revenueLabel]} />
                        <Legend />
                        <Line type="monotone" dataKey="revenue" name={revenueLabel} stroke="#0F6E5C" strokeWidth={3} dot={{ r: 5 }} />
                      </LineChart>
                    </ResponsiveContainer>
                  </div>
                </div>

                {/* Occupancy Donut Chart */}
                <div className="lg:col-span-1 bg-white p-6 rounded-3xl border border-gray-100 shadow-sm flex flex-col justify-between">
                  <h3 className="font-serif text-lg font-bold text-gray-800 mb-4 flex items-center gap-2">
                    <Bed className="w-5 h-5 text-primary" />
                    <span>{t('Suite Occupancy Rates', '客房状态分布')}</span>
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
                            <Cell key={entry.code} fill={COLORS[index % COLORS.length]} />
                          ))}
                        </Pie>
                        <Tooltip formatter={(value, name) => [formatNumber(value), name]} />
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
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('Resort Locations', '度假酒店')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('Manage details of brand hotels.', '管理旗下酒店的基本信息。')}</p>
            </div>
            <button 
              onClick={() => openHotelModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('Add Hotel', '添加酒店')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('Hotel Name', '酒店名称')}</th>
                  <th className="p-4">{t('Location', '所在地区')}</th>
                  <th className="p-4">{t('Rating', '星级')}</th>
                  <th className="p-4">{t('Contact', '联系电话')}</th>
                  <th className="p-4 text-right">{t('Actions', '操作')}</th>
                </tr>
              </thead>
              <tbody>
                {!loadingEntities && hotels.length === 0 && (
                  <tr><td colSpan={5} className="p-6 text-center text-gray-500">{t('No hotels found.', '暂无酒店。')}</td></tr>
                )}
                {hotels.map((h) => (
                  <tr key={h.hotelId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800 flex items-center gap-3">
                      <img src={h.image} alt={data(h.hotelName)} className="w-10 h-10 object-cover rounded-xl" />
                      <span>{data(h.hotelName)}</span>
                    </td>
                    <td className="p-4 text-gray-500">{t(`${data(h.city)}, ${data(h.country)}`, `${data(h.country)} · ${data(h.city)}`)}</td>
                    <td className="p-4 font-bold text-accent-gold flex items-center gap-1"><Star className="w-3.5 h-3.5 fill-accent-gold" /> {formatNumber(h.starRating)}</td>
                    <td className="p-4 text-gray-500">{h.contactNumber}</td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button aria-label={t('Edit hotel', '编辑酒店')} onClick={() => openHotelModal(h)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button aria-label={t('Delete hotel', '删除酒店')} onClick={() => handleDeleteHotel(h.hotelId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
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
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('Hotel Room Suites', '酒店客房')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('Manage suite capacity, pricing, and availability states.', '管理客房的入住人数、价格和可用状态。')}</p>
            </div>
            <button 
              onClick={() => openRoomModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('Add Suite', '添加客房')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('Suite Room', '客房')}</th>
                  <th className="p-4">{t('Hotel Branch', '所属酒店')}</th>
                  <th className="p-4">{t('Category', '房型')}</th>
                  <th className="p-4">{t('Price / Night', '每晚价格')}</th>
                  <th className="p-4">{t('Status', '状态')}</th>
                  <th className="p-4 text-right">{t('Actions', '操作')}</th>
                </tr>
              </thead>
              <tbody>
                {!loadingEntities && rooms.length === 0 && (
                  <tr><td colSpan={6} className="p-6 text-center text-gray-500">{t('No rooms found.', '暂无客房。')}</td></tr>
                )}
                {rooms.map((r) => (
                  <tr key={r.roomId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800">{t(`Suite ${r.roomNumber}`, `${r.roomNumber} 号客房`)}</td>
                    <td className="p-4 text-gray-500">{data(r.hotelName)}</td>
                    <td className="p-4 text-gray-500">{data(r.categoryName)}</td>
                    <td className="p-4 font-bold text-primary">{formatRupees(r.pricePerNight)}</td>
                    <td className="p-4">
                      <span className={`px-2 py-0.5 rounded-full text-[9px] font-bold ${r.roomStatus === 'AVAILABLE' ? 'bg-primary/10 text-primary' : 'bg-amber-100 text-amber-600'}`}>
                        {status(r.roomStatus)}
                      </span>
                    </td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button aria-label={t('Edit room', '编辑客房')} onClick={() => openRoomModal(r)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button aria-label={t('Delete room', '删除客房')} onClick={() => handleDeleteRoom(r.roomId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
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
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('Resort Staff Directory', '度假村员工名录')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('Manage hotel employees and assigned duties.', '管理酒店员工及其岗位。')}</p>
            </div>
            <button 
              onClick={() => openStaffModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('Add Staff', '添加员工')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('Employee', '员工姓名')}</th>
                  <th className="p-4">{t('Email', '邮箱')}</th>
                  <th className="p-4">{t('Role', '岗位')}</th>
                  <th className="p-4">{t('Assigned Location', '所属酒店')}</th>
                  <th className="p-4">{t('Salary', '薪资')}</th>
                  <th className="p-4 text-right">{t('Actions', '操作')}</th>
                </tr>
              </thead>
              <tbody>
                {!loadingEntities && staff.length === 0 && (
                  <tr><td colSpan={6} className="p-6 text-center text-gray-500">{t('No staff members found.', '暂无员工。')}</td></tr>
                )}
                {staff.map((s) => (
                  <tr key={s.staffId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-bold text-gray-800">{s.firstName} {s.lastName}</td>
                    <td className="p-4 text-gray-500">{s.email}</td>
                    <td className="p-4 text-gray-500">{staffRole(s.role)}</td>
                    <td className="p-4 text-gray-500">{data(s.assignedHotelName)}</td>
                    <td className="p-4 font-semibold text-gray-700">{formatRupees(s.salary)}</td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button aria-label={t('Edit staff member', '编辑员工')} onClick={() => openStaffModal(s)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button aria-label={t('Remove staff member', '移除员工')} onClick={() => handleDeleteStaff(s.staffId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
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
              <h3 className="font-serif text-xl font-bold text-gray-900">{t('Promo Coupons', '促销优惠券')}</h3>
              <p className="text-[10px] text-gray-400 mt-0.5">{t('Manage seasonal marketing campaign discount percentages.', '管理促销活动的优惠券及折扣。')}</p>
            </div>
            <button 
              onClick={() => openPromoModal()}
              className="px-4 py-2 bg-primary hover:bg-primary-dark text-white rounded-xl text-xs font-bold flex items-center gap-1.5 transition shadow"
            >
              <Plus className="w-4 h-4" />
              <span>{t('Add Coupon', '添加优惠券')}</span>
            </button>
          </div>

          <div className="bg-white rounded-3xl border border-gray-100 shadow-sm overflow-hidden overflow-x-auto text-xs">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="bg-gray-50 border-b border-gray-100 font-bold text-gray-500 uppercase tracking-wider">
                  <th className="p-4">{t('Coupon Code', '优惠码')}</th>
                  <th className="p-4">{t('Discount (%)', '折扣（%）')}</th>
                  <th className="p-4">{t('Valid From', '生效日期')}</th>
                  <th className="p-4">{t('Valid To', '到期日期')}</th>
                  <th className="p-4">{t('Status', '状态')}</th>
                  <th className="p-4 text-right">{t('Actions', '操作')}</th>
                </tr>
              </thead>
              <tbody>
                {!loadingEntities && promos.length === 0 && (
                  <tr><td colSpan={6} className="p-6 text-center text-gray-500">{t('No coupons found.', '暂无优惠券。')}</td></tr>
                )}
                {promos.map((p) => (
                  <tr key={p.promotionId} className="border-b border-gray-50 hover:bg-gray-50 transition">
                    <td className="p-4 font-mono font-bold text-primary flex items-center gap-2"><Tag className="w-3.5 h-3.5" /> {p.title}</td>
                    <td className="p-4 font-bold text-gray-800">{p.discountPercentage == null ? '—' : formatNumber(p.discountPercentage / 100, { style: 'percent', maximumFractionDigits: 2 })}</td>
                    <td className="p-4 text-gray-500">{formatDate(p.startDate)}</td>
                    <td className="p-4 text-gray-500">{formatDate(p.endDate)}</td>
                    <td className="p-4">
                      <span className={`px-2 py-0.5 rounded-full text-[9px] font-bold ${p.status === 'ACTIVE' ? 'bg-primary/10 text-primary' : 'bg-red-50 text-red-500'}`}>
                        {status(p.status)}
                      </span>
                    </td>
                    <td className="p-4 text-right">
                      <div className="flex justify-end gap-2">
                        <button aria-label={t('Edit coupon', '编辑优惠券')} onClick={() => openPromoModal(p)} className="p-2 border border-gray-200 rounded-full hover:bg-gray-100 text-gray-500 transition"><Edit className="w-3.5 h-3.5" /></button>
                        <button aria-label={t('Delete coupon', '删除优惠券')} onClick={() => handleDeletePromo(p.promotionId)} className="p-2 border border-red-100 rounded-full hover:bg-red-50 text-red-500 transition"><Trash className="w-3.5 h-3.5" /></button>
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
              <button aria-label={t('Close', '关闭')} onClick={() => setShowModal(null)} className="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
                <X className="w-5 h-5" />
              </button>

              <h3 className="font-serif text-2xl font-bold text-gray-900 capitalize mb-6">
                {t(...MODAL_TITLES[showModal][editEntity ? 'edit' : 'add'])}
              </h3>

              {/* HOTEL MODAL FORM */}
              {showModal === 'hotel' && (
                <form onSubmit={handleHotelSubmit} className="flex flex-col gap-4">
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Hotel Name', '酒店名称')}</label>
                    <input type="text" required value={hotelForm.hotelName} onChange={(e) => setHotelForm(prev => ({ ...prev, hotelName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Description', '描述')}</label>
                    <textarea rows="3" value={hotelForm.description} onChange={(e) => setHotelForm(prev => ({ ...prev, description: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl resize-none" />
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('City', '城市')}</label>
                      <input type="text" required value={hotelForm.city} onChange={(e) => setHotelForm(prev => ({ ...prev, city: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Country', '国家')}</label>
                      <input type="text" required value={hotelForm.country} onChange={(e) => setHotelForm(prev => ({ ...prev, country: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Street Address', '详细地址')}</label>
                    <input type="text" required value={hotelForm.address} onChange={(e) => setHotelForm(prev => ({ ...prev, address: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Star Rating', '星级')}</label>
                      <input type="number" step="0.1" max="5" min="1" value={hotelForm.starRating} onChange={(e) => setHotelForm(prev => ({ ...prev, starRating: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Phone', '电话')}</label>
                      <input type="text" value={hotelForm.contactNumber} onChange={(e) => setHotelForm(prev => ({ ...prev, contactNumber: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Reservations Email', '预订联系邮箱')}</label>
                    <input type="email" value={hotelForm.email} onChange={(e) => setHotelForm(prev => ({ ...prev, email: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Image Cover URL', '封面图片网址')}</label>
                    <input type="text" value={hotelForm.image} onChange={(e) => setHotelForm(prev => ({ ...prev, image: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('Save Hotel', '保存酒店')}</button>
                </form>
              )}

              {/* ROOM MODAL FORM */}
              {showModal === 'room' && (
                <form onSubmit={handleRoomSubmit} className="flex flex-col gap-4">
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Hotel Branch', '所属酒店')}</label>
                    <select required value={roomForm.hotelId} onChange={(e) => setRoomForm(prev => ({ ...prev, hotelId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {hotels.map(h => <option key={h.hotelId} value={h.hotelId}>{data(h.hotelName)}</option>)}
                    </select>
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Suite Number', '房间号')}</label>
                      <input type="text" required value={roomForm.roomNumber} onChange={(e) => setRoomForm(prev => ({ ...prev, roomNumber: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Floor Level', '楼层')}</label>
                      <input type="number" required value={roomForm.floorNumber} onChange={(e) => setRoomForm(prev => ({ ...prev, floorNumber: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Room Category', '房型')}</label>
                    <select required value={roomForm.categoryId} onChange={(e) => setRoomForm(prev => ({ ...prev, categoryId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {categories.map(c => <option key={c.categoryId} value={c.categoryId}>{data(c.categoryName)}</option>)}
                    </select>
                  </div>
                  <div className="grid grid-cols-3 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Price / Night', '每晚价格')}</label>
                      <input type="number" required value={roomForm.pricePerNight} onChange={(e) => setRoomForm(prev => ({ ...prev, pricePerNight: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Capacity (Guests)', '最多入住人数')}</label>
                      <input type="number" required value={roomForm.capacity} onChange={(e) => setRoomForm(prev => ({ ...prev, capacity: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Room Size (Sq Ft)', '客房面积（平方英尺）')}</label>
                      <input type="number" required value={roomForm.roomSize} onChange={(e) => setRoomForm(prev => ({ ...prev, roomSize: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Room Status', '客房状态')}</label>
                    <select required value={roomForm.roomStatus} onChange={(e) => setRoomForm(prev => ({ ...prev, roomStatus: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      <option value="AVAILABLE">{status('AVAILABLE')}</option>
                      <option value="BOOKED">{status('BOOKED')}</option>
                      <option value="MAINTENANCE">{status('MAINTENANCE')}</option>
                    </select>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Suite Image URL', '客房图片网址')}</label>
                    <input type="text" value={roomForm.image} onChange={(e) => setRoomForm(prev => ({ ...prev, image: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('Save Suite', '保存客房')}</button>
                </form>
              )}

              {/* STAFF MODAL FORM */}
              {showModal === 'staff' && (
                <form onSubmit={handleStaffSubmit} className="flex flex-col gap-4">
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('First Name', '名')}</label>
                      <input type="text" required value={staffForm.firstName} onChange={(e) => setStaffForm(prev => ({ ...prev, firstName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Last Name', '姓')}</label>
                      <input type="text" required value={staffForm.lastName} onChange={(e) => setStaffForm(prev => ({ ...prev, lastName: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Email Address', '邮箱地址')}</label>
                    <input type="email" required value={staffForm.email} onChange={(e) => setStaffForm(prev => ({ ...prev, email: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Role Title', '岗位')}</label>
                    <select 
                      required 
                      value={staffForm.role} 
                      onChange={(e) => setStaffForm(prev => ({ ...prev, role: e.target.value }))} 
                      className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-xs font-semibold focus:outline-none"
                    >
                      <option value="">{t('Select Role', '选择岗位')}</option>
                      {Object.keys(STAFF_ROLES).map((role) => (
                        <option key={role} value={role}>{staffRole(role)}</option>
                      ))}
                    </select>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Salary (Monthly)', '月薪')}</label>
                    <input type="number" required value={staffForm.salary} onChange={(e) => setStaffForm(prev => ({ ...prev, salary: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Assigned Hotel Branch', '所属酒店')}</label>
                    <select required value={staffForm.assignedHotelId} onChange={(e) => setStaffForm(prev => ({ ...prev, assignedHotelId: parseInt(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      {hotels.map(h => <option key={h.hotelId} value={h.hotelId}>{data(h.hotelName)}</option>)}
                    </select>
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('Save Staff', '保存员工')}</button>
                </form>
              )}

              {/* PROMO MODAL FORM */}
              {showModal === 'promo' && (
                <form onSubmit={handlePromoSubmit} className="flex flex-col gap-4">
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Coupon Title', '优惠码')}</label>
                    <input type="text" required placeholder={t('e.g. SUMMER20', '例如 SUMMER20')} value={promoForm.title} onChange={(e) => setPromoForm(prev => ({ ...prev, title: e.target.value.toUpperCase() }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl font-mono text-center font-bold text-primary" />
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Discount Percentage (%)', '折扣百分比（%）')}</label>
                    <input type="number" required value={promoForm.discountPercentage} onChange={(e) => setPromoForm(prev => ({ ...prev, discountPercentage: parseFloat(e.target.value) }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                  </div>
                  <div className="grid grid-cols-2 gap-4">
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Valid From', '生效日期')}</label>
                      <input type="date" lang={language} required value={promoForm.startDate} onChange={(e) => setPromoForm(prev => ({ ...prev, startDate: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                    <div className="flex flex-col gap-1">
                      <label className="text-[9px] uppercase font-bold text-gray-400">{t('Valid To', '到期日期')}</label>
                      <input type="date" lang={language} required value={promoForm.endDate} onChange={(e) => setPromoForm(prev => ({ ...prev, endDate: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl text-center" />
                    </div>
                  </div>
                  <div className="flex flex-col gap-1">
                    <label className="text-[9px] uppercase font-bold text-gray-400">{t('Status', '状态')}</label>
                    <select required value={promoForm.status} onChange={(e) => setPromoForm(prev => ({ ...prev, status: e.target.value }))} className="px-4 py-2.5 bg-gray-50 border border-gray-100 rounded-xl">
                      <option value="ACTIVE">{status('ACTIVE')}</option>
                      <option value="EXPIRED">{status('EXPIRED')}</option>
                    </select>
                  </div>
                  <button type="submit" className="py-3 bg-primary text-white rounded-xl font-bold mt-2 hover:bg-primary-dark transition shadow">{t('Save Coupon', '保存优惠券')}</button>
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
