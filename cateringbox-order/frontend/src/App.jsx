import { useEffect, useState } from "react";
import {
  confirmOrder,
  createOrder,
  deliverOrder,
  fetchDailyReport,
  fetchHealth,
  fetchMenuItems,
  fetchOrderHistory,
  fetchOrders,
  increaseOrderQuantity,
} from "./api/ordersApi";

const INITIAL_FORM = {
  menuItemId: "1",
  companyName: "",
  deliveryDate: "2026-12-18",
  quantity: "10",
};

const STATUS_LABELS = {
  PENDING: "Chờ xác nhận",
  CONFIRMED: "Đã xác nhận",
  DELIVERED: "Đã giao",
  CANCELLED: "Đã huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [menuItems, setMenuItems] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", date: "" });
  const [banner, setBanner] = useState(null);
  const [increasePanel, setIncreasePanel] = useState(null);
  const [historyPanel, setHistoryPanel] = useState(null);
  const [deliverPanel, setDeliverPanel] = useState(null);
  const [reportDate, setReportDate] = useState("2026-12-15");
  const [report, setReport] = useState(null);
  const [reportError, setReportError] = useState(null);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData] = await Promise.all([fetchHealth(), fetchOrders(nextFilters)]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function loadReport(targetDate = reportDate) {
    try {
      setReportError(null);
      const data = await fetchDailyReport(targetDate);
      setReport(data);
    } catch (err) {
      setReport(null);
      setReportError(err.message);
    }
  }

  useEffect(() => {
    refreshList();
    fetchMenuItems()
      .then((data) => setMenuItems(data.menuItems))
      .catch((err) => setBanner({ type: "err", text: err.message }));
    loadReport("2026-12-15");
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const data = await createOrder({ ...form, menuItemId: Number(form.menuItemId), quantity: Number(form.quantity) });
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleConfirm(orderId) {
    try {
      await confirmOrder(orderId);
      setBanner({ type: "ok", text: `Đã xác nhận đơn #${orderId}` });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openIncrease(order) {
    setDeliverPanel(null);
    setIncreasePanel({ order, newQuantity: String(order.quantity + 5) });
  }

  async function handleIncreaseSubmit(event) {
    event.preventDefault();
    if (!increasePanel) return;
    const { order, newQuantity } = increasePanel;
    try {
      const data = await increaseOrderQuantity(order.id, Number(newQuantity));
      setBanner({
        type: "ok",
        text: `Đã tăng suất đơn #${order.id} lên ${data.order.quantity} suất (phí lần này: ${money(data.fee)})`,
      });
      setIncreasePanel(null);
      setHistoryPanel({ order: data.order, history: data.history });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleOpenHistory(orderId) {
    try {
      const data = await fetchOrderHistory(orderId);
      setHistoryPanel({ order: data.order, history: data.history });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openDeliver(order) {
    setIncreasePanel(null);
    setDeliverPanel({ order, lateMinutes: "0" });
  }

  async function handleDeliverSubmit(event) {
    event.preventDefault();
    if (!deliverPanel) return;
    const { order, lateMinutes } = deliverPanel;
    try {
      const data = await deliverOrder(order.id, lateMinutes);
      const updated = data.order;
      setBanner({
        type: "ok",
        text: `Đã giao đơn #${order.id} · Phí DV: ${money(updated.serviceFee)} · VAT: ${money(updated.vatAmount)} · Tổng: ${money(updated.totalAmount)}`,
      });
      setDeliverPanel(null);
      await refreshList();
      if (reportDate === today) {
        await loadReport(reportDate);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  function clearFilters() {
    const next = { status: "", date: "" };
    setFilters(next);
    refreshList(next);
  }

  return (
    <div>
      <h1>CateringBox</h1>
      <div className="meta">Đặt suất ăn cho công ty · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn suất ăn</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.menuItemId} onChange={(e) => setForm({ ...form, menuItemId: e.target.value })}>
            {menuItems.map((item) => (
              <option key={item.id} value={item.id}>
                {item.name} ({money(item.unitPrice)}/suất, {item.dailyLimit} suất/ngày)
              </option>
            ))}
          </select>
          <input
            placeholder="Tên công ty"
            value={form.companyName}
            onChange={(e) => setForm({ ...form, companyName: e.target.value })}
          />
          <span />
          <label>
            Ngày giao <input type="date" value={form.deliveryDate} onChange={(e) => setForm({ ...form, deliveryDate: e.target.value })} />
          </label>
          <label>
            Số suất <input type="number" min="5" value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} />
          </label>
          <button type="submit">Tạo đơn</button>
        </form>
      </div>

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <input
            type="date"
            aria-label="Lọc theo ngày giao"
            value={filters.date}
            onChange={(e) => changeFilter("date", e.target.value)}
          />
          {(filters.status || filters.date) && (
            <button type="button" className="secondary" onClick={clearFilters}>Xoá lọc</button>
          )}
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Món</th><th>Công ty</th><th>Ngày giao</th><th>Số suất</th><th>Tiền suất + tăng suất</th><th>Tổng tiền</th><th>Trạng thái</th><th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {orders.map((order) => (
              <tr key={order.id}>
                <td>{order.id}</td>
                <td>{order.menuItem?.name}</td>
                <td>{order.companyName}</td>
                <td>{order.deliveryDate}</td>
                <td>
                  <div>{order.quantity}</div>
                  <div className="sub-text">Đã tăng: {order.modifyCount}/2</div>
                </td>
                <td>{money(order.baseAmount + order.addedAmount)}</td>
                <td>
                  {order.status === "DELIVERED" ? (
                    <>
                      <div>{money(order.totalAmount)}</div>
                      <div className="sub-text">
                        DV: {money(order.serviceFee)} · VAT: {money(order.vatAmount)}
                        {order.lateMinutes > 0 ? ` · Trễ ${order.lateMinutes}p` : ""}
                      </div>
                    </>
                  ) : (
                    "—"
                  )}
                </td>
                <td>{STATUS_LABELS[order.status] || order.status}</td>
                <td>
                  <div className="actions">
                    {order.status === "PENDING" && (
                      <button type="button" onClick={() => handleConfirm(order.id)}>Xác nhận</button>
                    )}
                    {(order.status === "PENDING" || order.status === "CONFIRMED") && (
                      <button type="button" onClick={() => openIncrease(order)}>Tăng suất</button>
                    )}
                    {order.status === "CONFIRMED" && order.deliveryDate === today && (
                      <button type="button" onClick={() => openDeliver(order)}>Giao đơn</button>
                    )}
                    <button type="button" className="secondary" onClick={() => handleOpenHistory(order.id)}>Lịch sử</button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>

        {increasePanel && (
          <div className="inline-panel">
            <h4>
              Tăng suất cho đơn #{increasePanel.order.id} ({increasePanel.order.companyName}) — hiện tại:{" "}
              {increasePanel.order.quantity} suất
            </h4>
            <form className="inline-form" onSubmit={handleIncreaseSubmit}>
              <label>
                Số suất mới{" "}
                <input
                  type="number"
                  min={increasePanel.order.quantity + 1}
                  max={increasePanel.order.quantity + 30}
                  value={increasePanel.newQuantity}
                  onChange={(e) => setIncreasePanel({ ...increasePanel, newQuantity: e.target.value })}
                />
              </label>
              <button type="submit">Lưu tăng suất</button>
              <button type="button" className="secondary" onClick={() => setIncreasePanel(null)}>Đóng</button>
            </form>
          </div>
        )}

        {deliverPanel && (
          <div className="inline-panel">
            <h4>
              Giao đơn #{deliverPanel.order.id} ({deliverPanel.order.companyName}) — Tạm tính:{" "}
              {money(deliverPanel.order.baseAmount + deliverPanel.order.addedAmount)}
            </h4>
            <form className="inline-form" onSubmit={handleDeliverSubmit}>
              <label>
                Số phút trễ{" "}
                <input
                  type="number"
                  min="0"
                  value={deliverPanel.lateMinutes}
                  onChange={(e) => setDeliverPanel({ ...deliverPanel, lateMinutes: e.target.value })}
                />
              </label>
              <button type="submit">Xác nhận giao</button>
              <button type="button" className="secondary" onClick={() => setDeliverPanel(null)}>Đóng</button>
            </form>
          </div>
        )}

        {historyPanel && (
          <div className="inline-panel">
            <h4>
              Lịch sử tăng suất — Đơn #{historyPanel.order.id} ({historyPanel.order.companyName})
            </h4>
            {historyPanel.history.length === 0 ? (
              <div className="sub-text">Chưa có lịch sử tăng suất được lưu trong cơ sở dữ liệu.</div>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>ID</th><th>Ngày thực hiện</th><th>Số suất cũ</th><th>Số suất mới</th><th>Số suất thêm</th><th>Phí tăng suất</th>
                  </tr>
                </thead>
                <tbody>
                  {historyPanel.history.map((item) => (
                    <tr key={item.id}>
                      <td>{item.id}</td>
                      <td>{item.changedDate}</td>
                      <td>{item.oldQuantity}</td>
                      <td>{item.newQuantity}</td>
                      <td>+{item.addedQuantity}</td>
                      <td>{money(item.fee)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            <div style={{ marginTop: 10 }}>
              <button type="button" className="secondary" onClick={() => setHistoryPanel(null)}>Đóng lịch sử</button>
            </div>
          </div>
        )}
      </div>

      <div className="card">
        <h3>Báo cáo theo ngày giao</h3>
        <form
          className="inline-form"
          onSubmit={(e) => {
            e.preventDefault();
            loadReport(reportDate);
          }}
        >
          <label>
            Ngày giao{" "}
            <input
              type="date"
              aria-label="Ngày báo cáo"
              value={reportDate}
              onChange={(e) => setReportDate(e.target.value)}
            />
          </label>
          <button type="submit">Xem báo cáo</button>
        </form>
        {reportError && <div className="banner err" style={{ marginTop: 12 }}>{reportError}</div>}
        {report && (
          <div className="report-grid">
            <div className="report-box">
              <div className="report-label">Số đơn đã giao</div>
              <div className="report-value">{report.deliveredOrderCount}</div>
            </div>
            <div className="report-box">
              <div className="report-label">Tổng số suất đã giao</div>
              <div className="report-value">{report.deliveredQuantity} / {report.totalDailyLimit}</div>
            </div>
            <div className="report-box">
              <div className="report-label">Tỷ lệ lấp đầy</div>
              <div className="report-value">{report.fillRatePercent}%</div>
            </div>
            <div className="report-box">
              <div className="report-label">Doanh thu</div>
              <div className="report-value">{money(report.totalRevenue)}</div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
