import dayjs from 'dayjs';
import duration from 'dayjs/plugin/duration';
import { formatByUserTz } from '../../../common-lib/time';

dayjs.extend(duration);

export interface ICostTime {
  h?: number,
  m?: number,
  s: number
}
// 获取 cookie object
export function getCookie (key) {
  const cookieStr = document.cookie || ''
  const cookieArr = cookieStr.split(';').filter(v => v)
  const cookieObj = cookieArr.reduce((res, cookieItem) => {
      const [key, value] = cookieItem.split('=')
      const cKey = (key || '').trim()
      const cVal = (value || '').trim()
      res[cKey] = cVal
      return res
  }, {})
  return cookieObj[key] || ''
}

/**
 * 检查是不是 object 类型
 * @param item
 * @returns {boolean}
 */
export function isObject(item) {
  return (item && Object.prototype.toString.apply(item) === '[object Object]');
}


/**
 * 深度合并多个对象
 * @param objectArray 待合并列表
 * @returns {object} 合并后的对象
 */
export function deepMerge(...objectArray) {
  return objectArray.reduce((acc, obj) => {
    Object.keys(obj || {}).forEach((key) => {
      const pVal = acc[key];
      const oVal = obj[key];

      if (isObject(pVal) && isObject(oVal)) {
        acc[key] = deepMerge(pVal, oVal);
      } else {
        acc[key] = oVal;
      }
    });

    return acc;
  }, {});
}

/**
 * 时间格式化
 * @param val 待格式化时间
 * @param format 格式
 * @returns 格式化后的时间
 */
export function timeFormatter(val, format = 'YYYY-MM-DD HH:mm:ss') {
  if (val === null || val === undefined || val === '') return '--';
  return formatByUserTz(val, undefined, format);
}

/**
 * 将毫秒耗时格式化为时分秒。
 * 超过 24 小时时使用总小时数，避免 duration.hours() 丢掉整天数。
 */
export function formatCostTime(val): ICostTime {
  const time = dayjs.duration(val || 0);
  const h = Math.floor(time.asHours());
  const m = time.minutes();
  const s = time.seconds();
  const showTime: ICostTime = {
    s,
  };
  if (m) showTime.m = m;
  if (h) showTime.h = h;
  return showTime;
}


// 获取 cookie object
export function getCookies(strCookie = document.cookie): any {
  if (!strCookie) {
    return {};
  }
  const arrCookie = strCookie.split('; ');// 分割
  const cookiesObj = {};
  arrCookie.forEach((cookieStr) => {
    const arr = cookieStr.split('=');
    const [key, value] = arr;
    if (key) {
      cookiesObj[key] = value;
    }
  });
  return cookiesObj;
}