<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ include file="includes/taglibs.jspf" %>
<%@ include file="includes/head.jspf" %>
<%@ include file="includes/navbar.jspf" %>

<c:set var="displayName" value="${msg.name(viewUser.firstName, viewUser.lastName)}" />
<div class="max-w-7xl mx-auto px-6 py-12 min-h-screen">
  <!-- 页头：头像/欢迎语，右侧两个标签页按钮（我的预订、编辑资料）的点击由本页内联脚本处理 -->
  <div class="flex flex-col md:flex-row items-center justify-between gap-6 mb-12 bg-white p-8 rounded-3xl border border-gray-100 shadow-sm">
    <div class="flex items-center gap-4">
      <div id="header-avatar-box" class="w-16 h-16 bg-primary/10 rounded-full flex items-center justify-center overflow-hidden border border-primary/10">
        <c:choose>
          <c:when test="${not empty viewUser.profileImage}">
            <img id="header-avatar" src="${fn:escapeXml(viewUser.profileImage)}" alt="${fn:escapeXml(displayName)}" class="w-full h-full object-cover" />
          </c:when>
          <c:otherwise>
            <span id="header-initial" class="font-serif text-2xl font-bold text-primary uppercase"><c:out value="${fn:toUpperCase(fn:substring(displayName, 0, 1))}" /></span>
          </c:otherwise>
        </c:choose>
      </div>
      <div>
        <h1 id="header-welcome" class="font-serif text-2xl sm:text-3xl font-bold text-gray-900">${msg.fmt('customer.welcome', displayName)}</h1>
        <span class="text-xs text-gray-400">${msg.t('customer.member')}</span>
      </div>
    </div>

    <div class="flex gap-4">
      <button type="button" data-dash-tab="bookings" class="px-5 py-2.5 rounded-xl text-xs font-bold transition bg-primary text-white">${msg.t('customer.myBookings')}</button>
      <button type="button" data-dash-tab="profile" class="px-5 py-2.5 rounded-xl text-xs font-bold transition bg-gray-50 text-gray-600 hover:bg-gray-100">${msg.t('customer.editProfile')}</button>
    </div>
  </div>

  <!-- 预订面板：bookings 由服务端传入；状态徽章用 bookingStatus（PENDING/CONFIRMED/COMPLETED 等） -->
  <div data-dash-panel="bookings" class="flex flex-col gap-6">
    <div class="flex justify-between items-center">
      <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.yourReservations')}</h3>
      <span class="text-xs text-gray-400 font-semibold">${msg.fmt('customer.totalStays', bookings.size())}</span>
    </div>

    <c:choose>
      <c:when test="${empty bookings}">
        <div class="text-center py-20 bg-white rounded-3xl border border-dashed border-gray-100 flex flex-col items-center gap-3">
          <svg class="icon w-10 h-10 text-gray-300"><use href="#i-clock"/></svg>
          <h4 class="font-serif text-lg text-gray-500">${msg.t('customer.noBookings')}</h4>
          <p class="text-xs text-gray-400">${msg.t('customer.noBookingsDesc')}</p>
          <a href="${ctx}/home" class="mt-2 px-5 py-2 bg-primary text-white rounded-full text-xs font-bold">${msg.t('customer.findResorts')}</a>
        </div>
      </c:when>
      <c:otherwise>
        <div class="flex flex-col gap-6">
          <c:forEach var="booking" items="${bookings}">
            <c:set var="expiredPending" value="${expiredPendingIds.contains(booking.bookingId)}" />
            <div class="bg-white rounded-3xl border border-gray-100 hover:shadow-lg transition p-6 flex flex-col md:flex-row justify-between gap-6 shadow-sm">
              <div class="flex items-start gap-4">
                <div class="w-12 h-12 bg-primary/10 rounded-2xl flex items-center justify-center text-primary shrink-0"><svg class="icon w-6 h-6"><use href="#i-calendar"/></svg></div>
                <div>
                  <h4 class="font-serif text-lg font-bold text-gray-900"><c:out value="${msg.hotelField(booking, 'hotelName')}" /></h4>
                  <span class="text-xs text-gray-400">${msg.fmt('customer.suite', booking.roomNumber, booking.guestCount, msg.t(booking.guestCount == 1 ? 'unit.guest' : 'unit.guests'))}</span>
                  <div class="flex gap-4 text-[11px] font-semibold text-gray-500 mt-2">
                    <span>${msg.t('customer.checkIn')} <span class="text-gray-800">${booking.checkInDate}</span></span>
                    <span>${msg.t('customer.checkOut')} <span class="text-gray-800">${booking.checkOutDate}</span></span>
                  </div>
                </div>
              </div>

              <div class="flex flex-col justify-between items-end gap-4 min-w-[150px] text-right self-stretch">
                <div>
                  <span class="text-lg font-bold text-primary">¥${booking.totalAmount.stripTrailingZeros().toPlainString()}</span>
                  <span class="block text-[10px] font-bold uppercase tracking-wider ${booking.bookingStatus eq 'CONFIRMED' ? 'text-primary' : booking.bookingStatus eq 'COMPLETED' ? 'text-blue-500' : 'text-amber-500'}">${msg.data(booking.bookingStatus)}</span>
                </div>

                <div class="flex gap-2 flex-wrap justify-end">
                  <c:if test="${booking.bookingStatus eq 'COMPLETED'}">
                    <button type="button" data-review-booking="${booking.bookingId}" data-review-hotel="${booking.hotelId}" data-review-name="${fn:escapeXml(msg.hotelField(booking, 'hotelName'))}"
                            class="px-4 py-2 border border-primary text-primary hover:bg-primary/5 rounded-full text-xs font-bold transition flex items-center gap-1.5">
                      <svg class="icon w-3.5 h-3.5"><use href="#i-pen-tool"/></svg>
                      <span>${msg.t('customer.reviewStay')}</span>
                    </button>
                  </c:if>

                  <c:if test="${booking.bookingStatus eq 'PENDING'}">
                    <c:choose>
                      <c:when test="${expiredPending}">
                        <span class="px-4 py-2 bg-red-50 text-red-500 rounded-full text-xs font-bold">${msg.t('customer.expired')}</span>
                      </c:when>
                      <c:otherwise>
                        <a href="${ctx}/book?bookingId=${booking.bookingId}"
                           class="px-4 py-2 bg-secondary hover:bg-secondary-dark text-white rounded-full text-xs font-bold transition">${msg.t('customer.payNow')}</a>
                      </c:otherwise>
                    </c:choose>
                  </c:if>

                  <c:if test="${booking.bookingStatus eq 'PENDING' or booking.bookingStatus eq 'CONFIRMED'}">
                    <button type="button" data-cancel-booking="${booking.bookingId}" class="px-4 py-2 border border-red-200 text-red-500 hover:bg-red-50 rounded-full text-xs font-bold transition">${msg.t('customer.cancelBooking')}</button>
                  </c:if>

                  <button type="button" data-download-invoice class="p-2 border border-gray-200 hover:bg-gray-50 text-gray-500 rounded-full transition" title="${msg.t('customer.downloadInvoice')}">
                    <svg class="icon w-4 h-4"><use href="#i-download"/></svg>
                  </button>
                </div>
              </div>
            </div>
          </c:forEach>
        </div>
      </c:otherwise>
    </c:choose>
  </div>

  <!-- 资料面板：表单初值来自 viewUser，头像候选由服务端生成的 avatarSeeds 渲染 -->
  <div data-dash-panel="profile" class="hidden max-w-2xl bg-white p-8 rounded-3xl border border-gray-100 shadow-xl">
    <div class="mb-6">
      <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.editProfileTitle')}</h3>
      <p class="text-xs text-gray-400 mt-1">${msg.t('customer.editProfileDesc')}</p>
    </div>

    <form id="profile-form" class="flex flex-col gap-5">
      <div class="grid grid-cols-2 gap-4">
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.firstName')}</label>
          <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
            <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <input type="text" id="profile-first-name" required value="${fn:escapeXml(viewUser.firstName)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
          </div>
        </div>
        <div class="flex flex-col gap-1.5">
          <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.lastName')}</label>
          <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
            <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-user"/></svg>
            <input type="text" id="profile-last-name" required value="${fn:escapeXml(viewUser.lastName)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
          </div>
        </div>
      </div>

      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('register.phone')}</label>
        <div class="flex items-center gap-2.5 px-4 py-3 bg-gray-50 border border-gray-100 rounded-xl focus-within:border-primary focus-within:bg-white transition">
          <svg class="icon w-4 h-4 text-gray-400 shrink-0"><use href="#i-phone"/></svg>
          <input type="tel" id="profile-phone" value="${fn:escapeXml(viewUser.phone)}" class="w-full bg-transparent border-none text-xs font-semibold focus:outline-none" />
        </div>
      </div>

      <div class="flex flex-col gap-3">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.avatar')}</label>
        <div class="flex flex-wrap gap-4 items-center">
          <c:forEach var="avatarSeed" items="${avatarSeeds}">
            <c:set var="avatarUrl" value="https://api.dicebear.com/7.x/fun-emoji/svg?seed=${avatarSeed}" />
            <button type="button" data-avatar="${avatarUrl}"
                    class="w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 ${viewUser.profileImage eq avatarUrl ? 'border-primary scale-110 shadow-md ring-2 ring-primary/20' : 'border-gray-200'}">
              <img src="${avatarUrl}" alt="Avatar option" class="w-full h-full object-cover" />
            </button>
          </c:forEach>

          <label class="relative w-12 h-12 rounded-full border-2 border-dashed border-gray-300 flex flex-col items-center justify-center cursor-pointer hover:border-primary hover:bg-gray-50 transition-all duration-200 text-gray-400 hover:text-primary" title="${msg.t('customer.uploadPhoto')}">
            <svg class="icon w-4 h-4"><use href="#i-upload"/></svg>
            <input type="file" id="avatar-upload" accept="image/*" class="hidden" />
          </label>

          <span id="uploading-label" class="hidden text-[10px] text-gray-400 font-semibold lux-pulse">${msg.t('customer.uploading')}</span>
        </div>
      </div>

      <input type="hidden" id="profile-image" value="${fn:escapeXml(viewUser.profileImage)}" />

      <button type="submit" id="profile-save" class="px-6 py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition shadow-md hover:shadow-lg mt-2 self-start">
        ${msg.t('customer.save')}
      </button>
    </form>
  </div>
</div>

<!-- 评价弹窗：从已完成订单的「评价」按钮打开，提交到评价接口后关闭 -->
<div id="review-modal" class="hidden fixed inset-0 z-50 items-center justify-center p-6 bg-black/50 backdrop-blur-sm">
  <div class="w-full max-w-md bg-white p-8 rounded-3xl shadow-2xl relative lux-modal">
    <button type="button" id="review-close" class="absolute top-6 right-6 text-gray-400 hover:text-gray-600 transition">
      <svg class="icon w-5 h-5"><use href="#i-x"/></svg>
    </button>
    <h3 class="font-serif text-2xl font-bold text-gray-900">${msg.t('customer.reviewTitle')}</h3>
    <p id="review-desc" class="text-xs text-gray-400 mt-1"></p>

    <form id="review-form" class="flex flex-col gap-5 mt-6">
      <div class="flex flex-col gap-2 items-center">
        <span class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.rating')}</span>
        <div class="flex gap-2" id="review-stars">
          <c:forEach begin="1" end="5" var="star">
            <button type="button" data-star="${star}" class="p-1 hover:scale-110 transition">
              <svg class="icon w-8 h-8 fill-accent-gold text-accent-gold"><use href="#i-star"/></svg>
            </button>
          </c:forEach>
        </div>
      </div>
      <div class="flex flex-col gap-1.5">
        <label class="text-[10px] uppercase font-bold tracking-wider text-gray-400">${msg.t('customer.reviewComment')}</label>
        <textarea id="review-comment" rows="4" required placeholder="${msg.t('customer.reviewPlaceholder')}" class="w-full p-4 bg-gray-50 border border-gray-100 rounded-2xl text-xs focus:outline-none focus:border-primary resize-none"></textarea>
      </div>
      <button type="submit" id="review-submit" class="w-full py-3.5 bg-primary hover:bg-primary-dark text-white text-xs font-bold rounded-xl transition">${msg.t('customer.submitReview')}</button>
    </form>
  </div>
</div>

<script>
  (function () {
    const tabs = document.querySelectorAll('[data-dash-tab]');
    const panels = document.querySelectorAll('[data-dash-panel]');
    tabs.forEach(function (tab) {
      tab.addEventListener('click', function () {
        tabs.forEach(function (other) {
          other.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition bg-gray-50 text-gray-600 hover:bg-gray-100';
        });
        tab.className = 'px-5 py-2.5 rounded-xl text-xs font-bold transition bg-primary text-white';
        panels.forEach(function (panel) {
          const active = panel.dataset.dashPanel === tab.dataset.dashTab;
          panel.classList.toggle('hidden', !active);
          if (active) {
            panel.classList.remove('lux-fade-in');
            void panel.offsetWidth;
            panel.classList.add('lux-fade-in');
          }
        });
      });
    });

    document.querySelectorAll('[data-download-invoice]').forEach(function (button) {
      button.addEventListener('click', function () { LUX.toast(LUX.t('customer.downloadToast'), 'info'); });
    });

    document.querySelectorAll('[data-cancel-booking]').forEach(function (button) {
      button.addEventListener('click', async function () {
        if (!window.confirm(LUX.t('customer.cancelConfirm'))) return;
        button.disabled = true;
        try {
          await LUX.api('PUT', '/bookings/' + button.dataset.cancelBooking + '/cancel');
          LUX.toast(LUX.t('customer.cancelSuccess'), 'success');
          setTimeout(function () { window.location.reload(); }, 600);
        } catch (e) {
          button.disabled = false;
          LUX.toast(e.message || LUX.t('customer.cancelFailed'), 'error');
        }
      });
    });

    // 资料：头像选择、图片上传与资料保存
    const imageInput = document.getElementById('profile-image');
    document.querySelectorAll('[data-avatar]').forEach(function (button) {
      button.addEventListener('click', function () {
        imageInput.value = button.dataset.avatar;
        document.querySelectorAll('[data-avatar]').forEach(function (other) {
          other.className = 'w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 border-gray-200';
        });
        button.className = 'w-12 h-12 rounded-full overflow-hidden border-2 transition-all duration-200 hover:scale-105 border-primary scale-110 shadow-md ring-2 ring-primary/20';
      });
    });

    document.getElementById('avatar-upload').addEventListener('change', async function (event) {
      const file = event.target.files[0];
      if (!file) return;
      const formData = new FormData();
      formData.append('file', file);
      const label = document.getElementById('uploading-label');
      label.classList.remove('hidden');
      try {
        const result = await LUX.api('POST', '/users/profile-image', formData);
        imageInput.value = result.url;
        LUX.toast(LUX.t('customer.imageUploaded'), 'success');
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.imageUploadFailed'), 'error');
      } finally {
        label.classList.add('hidden');
      }
    });

    document.getElementById('profile-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      const save = document.getElementById('profile-save');
      const payload = {
        firstName: document.getElementById('profile-first-name').value,
        lastName: document.getElementById('profile-last-name').value,
        phone: document.getElementById('profile-phone').value,
        profileImage: imageInput.value
      };
      save.disabled = true;
      save.textContent = LUX.t('customer.saving');
      try {
        await LUX.api('PUT', '/users/profile', payload);
        const user = LUX.user();
        if (user) {
          user.firstName = payload.firstName;
          user.lastName = payload.lastName;
          user.phone = payload.phone;
          user.profileImage = payload.profileImage;
          LUX.saveUser(user);
        }
        LUX.toast(LUX.t('customer.profileUpdated'), 'success');
        // 重新从数据库渲染，让页面显示保存后的真实值，并回到「编辑资料」标签页。
        try {
          sessionStorage.setItem('lux:active-tab', 'profile');
        } catch (e) {
          // 忽略异常：页签还原失败不影响已完成的保存。
        }
        setTimeout(function () { window.location.reload(); }, 500);
        return;
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.profileUpdated'), 'error');
      } finally {
        save.disabled = false;
        save.textContent = LUX.t('customer.save');
      }
    });

    // 评价弹窗：星级点选、提交与关闭
    const modal = document.getElementById('review-modal');
    const stars = document.querySelectorAll('[data-star]');
    let rating = 5;
    let reviewHotelId = null;

    function paintStars() {
      stars.forEach(function (star) {
        const icon = star.querySelector('svg');
        if (Number(star.dataset.star) <= rating) {
          icon.classList.add('fill-accent-gold', 'text-accent-gold');
          icon.classList.remove('text-gray-200');
        } else {
          icon.classList.remove('fill-accent-gold', 'text-accent-gold');
          icon.classList.add('text-gray-200');
        }
      });
    }

    stars.forEach(function (star) {
      star.addEventListener('click', function () {
        rating = Number(star.dataset.star);
        paintStars();
      });
    });

    document.querySelectorAll('[data-review-booking]').forEach(function (button) {
      button.addEventListener('click', function () {
        reviewHotelId = button.dataset.reviewHotel;
        rating = 5;
        paintStars();
        document.getElementById('review-comment').value = '';
        document.getElementById('review-desc').textContent = LUX.t('customer.reviewDesc', { hotel: button.dataset.reviewName });
        modal.classList.remove('hidden');
        modal.classList.add('flex');
      });
    });

    function closeReview() {
      modal.classList.add('hidden');
      modal.classList.remove('flex');
    }
    document.getElementById('review-close').addEventListener('click', closeReview);

    document.getElementById('review-form').addEventListener('submit', async function (event) {
      event.preventDefault();
      const button = document.getElementById('review-submit');
      button.disabled = true;
      button.textContent = LUX.t('customer.submitting');
      try {
        await LUX.api('POST', '/reviews', {
          userId: LUX.user().userId,
          hotelId: Number(reviewHotelId),
          rating: rating,
          comment: document.getElementById('review-comment').value
        });
        LUX.toast(LUX.t('customer.reviewSubmitted'), 'success');
        closeReview();
      } catch (e) {
        LUX.toast(e.message || LUX.t('customer.reviewFailed'), 'error');
      } finally {
        button.disabled = false;
        button.textContent = LUX.t('customer.submitReview');
      }
    });
  })();
</script>

<%@ include file="includes/footer.jspf" %>
</body>
</html>
