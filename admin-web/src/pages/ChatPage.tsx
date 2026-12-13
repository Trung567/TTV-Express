import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  MessageSquare,
  Phone,
  RefreshCw,
  Search,
  Send,
  User as UserIcon
} from 'lucide-react';
import { api, getApiError } from '../lib/api';
import { Badge, PageHeader, ToastBanner } from '../components/Ui';

interface ConversationItem {
  id: number;
  customer_id: number;
  customer_name: string;
  customer_phone: string;
  customer_email?: string | null;
  membership_tier?: string;
  last_message?: string | null;
  last_message_at: string;
  unread_for_admin: number;
  messages_count: number;
}

interface ChatMessage {
  id: number;
  conversation_id: number;
  sender_type: 'CUSTOMER' | 'ADMIN' | 'AI_BOT';
  sender_id?: number | null;
  sender_name?: string | null;
  content: string;
  created_at: string;
}

const formatTime = (iso?: string | null) => {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const mo = String(d.getMonth() + 1).padStart(2, '0');
  return `${hh}:${mm} ${dd}/${mo}`;
};

const tierLabel = (tier?: string) => {
  switch (tier) {
    case 'KIM_CUONG':
      return { text: 'Kim Cương', cls: 'border-cyan-200 bg-cyan-50 text-cyan-700' };
    case 'VANG':
      return { text: 'Vàng', cls: 'border-amber-200 bg-amber-50 text-amber-700' };
    case 'BAC':
      return { text: 'Bạc', cls: 'border-slate-200 bg-slate-100 text-slate-700' };
    default:
      return { text: 'Thành viên', cls: 'border-slate-200 bg-slate-50 text-slate-600' };
  }
};

export const ChatPage: React.FC = () => {
  const [conversations, setConversations] = useState<ConversationItem[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [selectedConv, setSelectedConv] = useState<ConversationItem | null>(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [search, setSearch] = useState('');
  const [inputText, setInputText] = useState('');
  const [sending, setSending] = useState(false);
  const [loadingList, setLoadingList] = useState(true);
  const [loadingMsgs, setLoadingMsgs] = useState(false);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const prevMsgCountRef = useRef<number>(0);

  const fetchConversations = useCallback(
    async (silent = false) => {
      if (!silent) setLoadingList(true);
      try {
        const res = await api.get('/chat/admin/conversations', {
          params: search.trim() ? { search: search.trim() } : {}
        });
        const list: ConversationItem[] = res.data?.data?.conversations || [];
        setConversations(list);
        if (!selectedId && list.length > 0) {
          setSelectedId(list[0].id);
        }
      } catch (err) {
        if (!silent) setToast({ type: 'error', text: getApiError(err) });
      } finally {
        if (!silent) setLoadingList(false);
      }
    },
    [search, selectedId]
  );

  const fetchMessages = useCallback(async (convId: number, silent = false) => {
    if (!silent) setLoadingMsgs(true);
    try {
      const res = await api.get(`/chat/admin/conversations/${convId}/messages`);
      const data = res.data?.data;
      if (data) {
        setSelectedConv(data.conversation);
        setMessages(data.messages || []);
        // Cập nhật unread = 0 trong danh sách bên trái
        setConversations((prev) =>
          prev.map((c) => (c.id === convId ? { ...c, unread_for_admin: 0 } : c))
        );
      }
    } catch (err) {
      if (!silent) setToast({ type: 'error', text: getApiError(err) });
    } finally {
      if (!silent) setLoadingMsgs(false);
    }
  }, []);

  useEffect(() => {
    fetchConversations();
  }, [fetchConversations]);

  useEffect(() => {
    if (selectedId) {
      prevMsgCountRef.current = 0;
      fetchMessages(selectedId, false);
    } else {
      setSelectedConv(null);
      setMessages([]);
    }
  }, [selectedId, fetchMessages]);

  // Tự động cập nhật hội thoại & tin nhắn mỗi 2.5 giây
  useEffect(() => {
    const timer = setInterval(() => {
      fetchConversations(true);
      if (selectedId) {
        fetchMessages(selectedId, true);
      }
    }, 2500);
    return () => clearInterval(timer);
  }, [fetchConversations, fetchMessages, selectedId]);

  // Tự cuộn xuống cuối khi có tin nhắn mới
  useEffect(() => {
    if (messages.length > prevMsgCountRef.current) {
      messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
    }
    prevMsgCountRef.current = messages.length;
  }, [messages]);

  const handleSend = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    if (!selectedId || !inputText.trim() || sending) return;

    const text = inputText.trim();
    setSending(true);
    try {
      const res = await api.post(`/chat/admin/conversations/${selectedId}/messages`, {
        content: text
      });
      const created: ChatMessage = res.data?.data;
      if (created) {
        setMessages((prev) => [...prev, created]);
        setConversations((prev) =>
          prev.map((c) =>
            c.id === selectedId
              ? { ...c, last_message: text, last_message_at: created.created_at, unread_for_admin: 0 }
              : c
          )
        );
      }
      setInputText('');
    } catch (err) {
      setToast({ type: 'error', text: getApiError(err) });
    } finally {
      setSending(false);
    }
  };

  return (
    <div>
      <PageHeader
        title="Hỗ trợ khách hàng"
        actions={
          <button
            onClick={() => {
              fetchConversations(false);
              if (selectedId) fetchMessages(selectedId, false);
            }}
            className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 shadow-xs hover:bg-slate-50 transition"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Làm mới
          </button>
        }
      />

      <div className="grid h-[calc(100vh-11rem)] min-h-[540px] grid-cols-1 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs lg:grid-cols-12">
        {/* CỘT TRÁI: DANH SÁCH KHÁCH HÀNG */}
        <div className="flex flex-col border-b border-slate-200 lg:col-span-4 lg:border-r lg:border-b-0">
          <div className="border-b border-slate-100 p-3.5">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Tìm tên, SĐT khách hàng..."
                className="w-full rounded-xl border border-slate-200 bg-slate-50 py-2 pl-9 pr-3 text-sm text-slate-800 outline-none focus:border-[#C8102E] focus:bg-white transition"
              />
            </div>
          </div>

          <div className="flex-1 overflow-y-auto divide-y divide-slate-100">
            {loadingList ? (
              <div className="p-6 text-center text-sm text-slate-400">Đang tải danh sách chat...</div>
            ) : conversations.length === 0 ? (
              <div className="flex flex-col items-center justify-center p-8 text-center">
                <MessageSquare className="mb-2 h-9 w-9 text-slate-300" />
                <p className="text-sm font-semibold text-slate-600">Chưa có hội thoại nào</p>
                <p className="mt-1 text-xs text-slate-400">
                  Khi khách hàng nhắn trong mục "Chat với Admin" trên app, hội thoại sẽ xuất hiện tại đây.
                </p>
              </div>
            ) : (
              conversations.map((conv) => {
                const isSelected = conv.id === selectedId;
                return (
                  <button
                    key={conv.id}
                    onClick={() => setSelectedId(conv.id)}
                    className={`flex w-full items-start gap-3 px-4 py-3.5 text-left transition ${
                      isSelected ? 'bg-rose-50/80 border-l-4 border-[#C8102E]' : 'hover:bg-slate-50'
                    }`}
                  >
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-[#C8102E]/10 text-sm font-bold text-[#C8102E]">
                      {conv.customer_name?.charAt(0)?.toUpperCase() || 'K'}
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center justify-between gap-2">
                        <span className="truncate text-sm font-bold text-slate-900">
                          {conv.customer_name}
                        </span>
                        <span className="shrink-0 text-[11px] text-slate-400">
                          {formatTime(conv.last_message_at)}
                        </span>
                      </div>
                      <div className="text-[11px] font-medium text-slate-500">{conv.customer_phone}</div>
                      <div className="mt-1 flex items-center justify-between gap-2">
                        <p className="truncate text-xs text-slate-600">
                          {conv.last_message || 'Chưa có tin nhắn'}
                        </p>
                        {conv.unread_for_admin > 0 && (
                          <span className="flex h-5 min-w-5 shrink-0 items-center justify-center rounded-full bg-[#C8102E] px-1.5 text-[10px] font-bold text-white">
                            {conv.unread_for_admin > 99 ? '99+' : conv.unread_for_admin}
                          </span>
                        )}
                      </div>
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>

        {/* CỘT PHẢI: KHUNG CHAT TRỰC TIẾP */}
        <div className="flex min-h-0 flex-col bg-slate-50/50 lg:col-span-8">
          {!selectedConv ? (
            <div className="flex flex-1 flex-col items-center justify-center p-8 text-center">
              <div className="mb-3 flex h-14 w-14 items-center justify-center rounded-2xl bg-rose-50 text-[#C8102E]">
                <MessageSquare className="h-7 w-7" />
              </div>
              <p className="text-base font-bold text-slate-800">Chọn khách hàng để bắt đầu hỗ trợ</p>
              <p className="mt-1 max-w-sm text-xs text-slate-500">
                Tin nhắn từ App Android sẽ tự động cập nhật trực tiếp tại cửa sổ này.
              </p>
            </div>
          ) : (
            <>
              {/* Header thông tin khách hàng */}
              <div className="border-b border-slate-200 bg-white px-5 py-3.5">
                <div className="flex items-center gap-3">
                  <div className="flex h-10 w-10 items-center justify-center rounded-full bg-[#C8102E] text-sm font-bold text-white">
                    {selectedConv.customer_name?.charAt(0)?.toUpperCase() || <UserIcon className="h-4 w-4" />}
                  </div>
                  <div>
                    <div className="flex items-center gap-2">
                      <h2 className="text-sm font-bold text-slate-900">{selectedConv.customer_name}</h2>
                      <Badge className={tierLabel(selectedConv.membership_tier).cls}>
                        {tierLabel(selectedConv.membership_tier).text}
                      </Badge>
                    </div>
                    <div className="mt-0.5 flex items-center gap-3 text-xs text-slate-500">
                      <span className="inline-flex items-center gap-1">
                        <Phone className="h-3 w-3" />
                        {selectedConv.customer_phone}
                      </span>
                      {selectedConv.customer_email && <span>{selectedConv.customer_email}</span>}
                    </div>
                  </div>
                </div>
              </div>

              {/* Nội dung tin nhắn */}
              <div className="flex-1 space-y-3 overflow-y-auto px-5 py-4">
                {loadingMsgs && messages.length === 0 ? (
                  <div className="py-10 text-center text-sm text-slate-400">Đang tải lịch sử tin nhắn...</div>
                ) : (
                  messages.map((m) => {
                    const isAdmin = m.sender_type === 'ADMIN';
                    return (
                      <div key={m.id} className={`flex ${isAdmin ? 'justify-end' : 'justify-start'}`}>
                        <div
                          className={`max-w-[78%] rounded-2xl px-4 py-2.5 shadow-xs ${
                            isAdmin
                              ? 'rounded-br-sm bg-[#C8102E] text-white'
                              : 'rounded-bl-sm border border-slate-200 bg-white text-slate-800'
                          }`}
                        >
                          <div
                            className={`mb-1 text-[10px] font-semibold ${
                              isAdmin ? 'text-rose-100' : 'text-slate-400'
                            }`}
                          >
                            {isAdmin ? m.sender_name || 'Quản trị viên' : selectedConv.customer_name} •{' '}
                            {formatTime(m.created_at)}
                          </div>
                          <p className="whitespace-pre-wrap text-sm leading-relaxed">{m.content}</p>
                        </div>
                      </div>
                    );
                  })
                )}
                <div ref={messagesEndRef} />
              </div>

              {/* Ô nhập tin nhắn */}
              <form
                onSubmit={handleSend}
                className="flex items-center gap-2.5 border-t border-slate-200 bg-white px-4 py-3"
              >
                <input
                  value={inputText}
                  onChange={(e) => setInputText(e.target.value)}
                  placeholder={`Nhắn tin hỗ trợ ${selectedConv.customer_name}...`}
                  className="flex-1 rounded-xl border border-slate-200 bg-slate-50 px-4 py-2.5 text-sm text-slate-800 outline-none focus:border-[#C8102E] focus:bg-white transition"
                />
                <button
                  type="submit"
                  disabled={sending || !inputText.trim()}
                  className="inline-flex items-center gap-2 rounded-xl bg-[#C8102E] px-4 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-[#A60D26] disabled:opacity-50 transition"
                >
                  <Send className="h-4 w-4" />
                  Gửi
                </button>
              </form>
            </>
          )}
        </div>
      </div>

      <ToastBanner toast={toast} onClose={() => setToast(null)} />
    </div>
  );
};
