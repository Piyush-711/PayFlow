import React from 'react';
import { CheckCircle2, Clock, AlertTriangle, RotateCcw, CircleDot, RefreshCw } from 'lucide-react';
import { KafkaEventLog, PaymentStatus } from '../types/payflow';

export const PaymentStatusBadge: React.FC<{ status: PaymentStatus }> = ({ status }) => {
  const styles: Record<PaymentStatus, { bg: string; text: string; icon: React.ReactNode; label: string }> = {
    CREATED: {
      bg: 'bg-[#F1F5F9] border-[#E2E8F0]',
      text: 'text-[#475569]',
      icon: <CircleDot className="w-3 h-3" />,
      label: 'Created',
    },
    AUTHORIZED: {
      bg: 'bg-[#EEF2FF] border-[#C7D2FE]',
      text: 'text-[#4338CA]',
      icon: <Clock className="w-3 h-3" />,
      label: 'Authorized',
    },
    CAPTURED: {
      bg: 'bg-[#E3F9EE] border-[#A7F3D0]',
      text: 'text-[#0E6245]',
      icon: <CheckCircle2 className="w-3 h-3" />,
      label: 'Captured',
    },
    REFUNDED: {
      bg: 'bg-[#F3E8FF] border-[#DDD6FE]',
      text: 'text-[#6D28D9]',
      icon: <RotateCcw className="w-3 h-3" />,
      label: 'Refunded',
    },
  };

  const s = styles[status];
  return (
    <span
      className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-medium border ${s.bg} ${s.text}`}
    >
      {s.icon}
      {s.label}
    </span>
  );
};

export const KafkaStatusBadge: React.FC<{ status: KafkaEventLog['status'] }> = ({ status }) => {
  const styles: Record<KafkaEventLog['status'], string> = {
    PUBLISHED: 'bg-[#F1F5F9] text-[#475569] border-[#E2E8F0]',
    PROCESSED: 'bg-[#E3F9EE] text-[#0E6245] border-[#A7F3D0]',
    RETRYING: 'bg-[#FEF3C7] text-[#92400E] border-[#FDE68A]',
    DLQ: 'bg-[#FCEEF2] text-[#CD3D64] border-[#FBCFE8]',
    REPLAYED: 'bg-[#EEF2FF] text-[#4338CA] border-[#C7D2FE]',
  };

  return (
    <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-md text-xs font-medium border ${styles[status]}`}>
      {status === 'RETRYING' && <RefreshCw className="w-3 h-3 animate-spin" />}
      {status === 'DLQ' && <AlertTriangle className="w-3 h-3" />}
      {status}
    </span>
  );
};
