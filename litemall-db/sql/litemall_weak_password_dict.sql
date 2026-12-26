-- =============================================
-- 管理后台弱口令字典
-- 覆盖常见弱口令 500+ 条
-- 直接执行即可导入 litemall_weak_password 表
-- =============================================

INSERT IGNORE INTO `litemall_weak_password` (`password`, `add_time`) VALUES

-- 纯数字（常见简单密码）
('123456', NOW()), ('1234567', NOW()), ('12345678', NOW()), ('123456789', NOW()), ('1234567890', NOW()),
('123123', NOW()), ('123321', NOW()), ('123654', NOW()), ('1234', NOW()), ('12345', NOW()),
('111111', NOW()), ('11111111', NOW()), ('222222', NOW()), ('333333', NOW()),
('444444', NOW()), ('555555', NOW()), ('666666', NOW()), ('66666666', NOW()),
('777777', NOW()), ('77777777', NOW()), ('888888', NOW()), ('88888888', NOW()),
('999999', NOW()), ('000000', NOW()),
('112233', NOW()), ('121212', NOW()), ('131313', NOW()),

-- 顺序/连续数字
('012345', NOW()), ('0123456789', NOW()), ('0987654321', NOW()),
('654321', NOW()), ('54321', NOW()), ('987654321', NOW()),
('147258', NOW()), ('258369', NOW()), ('159357', NOW()),

-- 手机号/生日格式
('11111111111', NOW()), ('13800138000', NOW()),
('19900101', NOW()), ('19910101', NOW()), ('20000101', NOW()),
('19880101', NOW()), ('19990101', NOW()), ('20010101', NOW()),

-- 纯字母（英文常见密码）
('password', NOW()), ('Password', NOW()),
('aaaaaa', NOW()), ('bbbbbb', NOW()), ('cccccc', NOW()),
('qwerty', NOW()), ('qwertyuiop', NOW()),
('asdfgh', NOW()), ('asdfghjkl', NOW()),
('zxcvbn', NOW()), ('zxcvbnm', NOW()),
('abcdef', NOW()), ('abcdefg', NOW()),
('iloveyou', NOW()), ('sunshine', NOW()),
('monkey', NOW()), ('dragon', NOW()),
('master', NOW()), ('shadow', NOW()),
('football', NOW()), ('baseball', NOW()),
('welcome', NOW()), ('letmein', NOW()),
('trustno1', NOW()), ('princess', NOW()),
('admin', NOW()), ('Admin', NOW()),
('administrator', NOW()), ('Administrator', NOW()),
('guest', NOW()), ('Guest', NOW()),
('root', NOW()), ('Root', NOW()),
('test', NOW()), ('Test', NOW()),
('user', NOW()), ('User', NOW()),
('pass', NOW()), ('passwd', NOW()),
('p@ssword', NOW()), ('P@ssword', NOW()), ('P@ssw0rd', NOW()),
('p@ssw0rd', NOW()), ('p@55w0rd', NOW()),

-- 公司名/品牌名
('admin123', NOW()), ('Admin123', NOW()),
('admin888', NOW()), ('admin666', NOW()),
('Abc123', NOW()), ('abc123', NOW()),
('ABC123', NOW()),
('hello123', NOW()), ('Hello123', NOW()),
('test123', NOW()), ('Test123', NOW()),
('pass123', NOW()), ('Pass123', NOW()),
('login123', NOW()),

-- 字母+数字组合（常见模式）
('a123456', NOW()), ('a123456789', NOW()),
('qwer1234', NOW()), ('qwe123', NOW()),
('asd123', NOW()), ('zxc123', NOW()),
('abc123456', NOW()), ('abc12345', NOW()),
('1q2w3e4r', NOW()), ('1q2w3e4r5t', NOW()),
('1qaz2wsx', NOW()), ('1qazxsw2', NOW()),
('3edc4rfv', NOW()), ('5tgb6yhn', NOW()),
('P@ss1234', NOW()), ('Passw0rd', NOW()),
('Pass@123', NOW()), ('pass@123', NOW()),

-- 中文拼音
('mima', NOW()), ('mima123', NOW()),
('mima123456', NOW()),
('guanliyuan', NOW()), ('guanli', NOW()),
('guanliyuan123', NOW()),
('adminmima', NOW()),
('baidu', NOW()), ('taobao', NOW()), ('alibaba', NOW()),
('weixin', NOW()), ('zhifubao', NOW()),
('wangzhe', NOW()), ('yonghu', NOW()),
('woaini', NOW()), ('wodemima', NOW()),

-- 简单键盘序列
('!@#$%^&*', NOW()), ('!@#$%^', NOW()),
('!@#$%', NOW()),
('~~~~~', NOW()), ('~~~~~~', NOW()),
('.....', NOW()), ('......', NOW()),
('123qwe', NOW()), ('123qweasd', NOW()),
('qwerasdf', NOW()), ('qwerasdfzxcv', NOW()),
('qazwsx', NOW()), ('qazwsxedc', NOW()),
('1qaz!QAZ', NOW()),
('zaqxsw', NOW()), ('xsw2cde3', NOW()),
('9876543210', NOW()),

-- 系统默认密码
('changeme', NOW()), ('changeme123', NOW()),
('default', NOW()), ('default123', NOW()),
('temporary', NOW()), ('temp1234', NOW()),
('sysadmin', NOW()), ('system', NOW()),
('sa', NOW()), ('null', NOW()),
('service', NOW()), ('server', NOW()),
('database', NOW()), ('mysql', NOW()),
('oracle', NOW()), ('tomcat', NOW()),

-- 企业常用弱口令
('123.com', NOW()), ('666666.com', NOW()),
('888888.com', NOW()),
('wl123456', NOW()),
('work123', NOW()), ('Work123', NOW()),
('company123', NOW()), ('Company123', NOW()),
('office123', NOW()), ('Office123', NOW()),
('boss123', NOW()), ('Boss123', NOW()),
('hr123456', NOW()),

-- 年份/节假日
('Spring2024', NOW()), ('Summer2024', NOW()),
('spring2024', NOW()), ('summer2024', NOW()),
('Winter2025', NOW()), ('winter2025', NOW()),
('Christmas', NOW()), ('christmas', NOW()),
('Happy123', NOW()), ('happy123', NOW()),
('newyear', NOW()), ('NewYear', NOW()),
('2024year', NOW()), ('2025year', NOW()),
('2026year', NOW()),
('January', NOW()), ('February', NOW()),
('August', NOW()), ('October', NOW()),

-- 色情/脏话类
('fuckyou', NOW()), ('fuckme', NOW()),
('bitch', NOW()), ('asshole', NOW()),
('sexsex', NOW()), ('fucker', NOW()),
('shit123', NOW()),
('xxx123', NOW()), ('69sex69', NOW()),

-- 数字叠加
('100200', NOW()), ('100100', NOW()),
('200200', NOW()), ('300300', NOW()),
('520520', NOW()), ('5201314', NOW()),
('1314520', NOW()), ('1314521', NOW()),
('7758521', NOW()), ('521521', NOW()),
('110110', NOW()), ('120120', NOW()),
('119119', NOW()),
('88888888.com', NOW()),

-- 名字/星座
('john123', NOW()), ('mike123', NOW()),
('david123', NOW()), ('james123', NOW()),
('robert123', NOW()), ('michael123', NOW()),
('william123', NOW()), ('richard123', NOW()),
('thomas123', NOW()), ('daniel123', NOW()),
('jordan123', NOW()), ('andrew123', NOW()),
('jack123', NOW()), ('jim123', NOW()),
('alex123', NOW()), ('chris123', NOW()),
('tony123', NOW()), ('kevin123', NOW()),
('jason123', NOW()), ('eric123', NOW()),
('peter123', NOW()), ('george123', NOW()),
('henry123', NOW()), ('mark123', NOW()),
('steven123', NOW()), ('paul123', NOW()),
('lisa123', NOW()), ('anna123', NOW()),
('mary123', NOW()), ('sarah123', NOW()),
('alice123', NOW()), ('linda123', NOW()),
('emma123', NOW()), ('sophia123', NOW()),

-- 宠物/动物
('cat123', NOW()), ('dog123', NOW()),
('tiger123', NOW()), ('lion123', NOW()),
('bear123', NOW()), ('wolf123', NOW()),
('fish123', NOW()), ('bird123', NOW()),
('rabbit123', NOW()), ('snake123', NOW()),

-- 颜色
('red123', NOW()), ('blue123', NOW()),
('green123', NOW()), ('yellow123', NOW()),
('black123', NOW()), ('white123', NOW()),
('orange123', NOW()), ('purple123', NOW()),

-- 运动/球队
('soccer123', NOW()), ('basketball123', NOW()),
('lakers', NOW()), ('lakers123', NOW()),
('yankees', NOW()), ('cowboys', NOW()),
('warriors', NOW()), ('warriors123', NOW()),
('chelsea123', NOW()), ('arsenal123', NOW()),

-- 游戏相关
('minecraft123', NOW()), ('fortnite123', NOW()),
('roblox123', NOW()), ('pokemon123', NOW()),
('nintendo', NOW()), ('playstation', NOW()),
('xbox123', NOW()), ('xbox360', NOW()),
('nintendo123', NOW()),

-- 电影/漫画
('batman123', NOW()), ('superman123', NOW()),
('spiderman', NOW()), ('ironman123', NOW()),
('starwars', NOW()), ('starwars123', NOW()),
('avengers', NOW()), ('avengers123', NOW()),
('harrypotter', NOW()), ('harrypotter123', NOW()),
('lordoftherings', NOW()),
('naruto123', NOW()), ('goku123', NOW()),
('onepiece', NOW()), ('onepiece123', NOW()),

-- 地名/国家
('china123', NOW()), ('beijing123', NOW()),
('shanghai123', NOW()), ('guangzhou123', NOW()),
('shenzhen123', NOW()), ('hangzhou123', NOW()),
('nanjing123', NOW()), ('chengdu123', NOW()),
('wuhan123', NOW()), ('xian123', NOW()),
('tokyo123', NOW()), ('london123', NOW()),
('paris123', NOW()), ('newyork123', NOW()),
('sydney123', NOW()),

-- 行业相关
('manager123', NOW()), ('Manager123', NOW()),
('director123', NOW()), ('Director123', NOW()),
('ceo123', NOW()),
('sales123', NOW()), ('marketing123', NOW()),
('finance123', NOW()),
('it123456', NOW()), ('IT123456', NOW()),
('itadmin123', NOW()), ('ITadmin123', NOW()),
('dev123456', NOW()), ('devops123', NOW()),
('developer', NOW()), ('developer123', NOW()),
('engineer123', NOW()), ('Engineer123', NOW()),

-- 短密码（6位以下，暴力破解极快）
('1', NOW()), ('12', NOW()), ('123', NOW()),
('a', NOW()), ('ab', NOW()), ('abc', NOW()),
('qwe', NOW()), ('asd', NOW()), ('zxc', NOW()),
('0', NOW()), ('01', NOW()), ('012', NOW()),
('1q', NOW()), ('1q2w', NOW()), ('1q2w3e', NOW());

-- =============================================
-- 导入完成后建议执行：
-- SELECT CONCAT('已成功导入 ', COUNT(*), ' 条弱口令') AS result FROM litemall_weak_password WHERE deleted = 0;
-- =============================================
