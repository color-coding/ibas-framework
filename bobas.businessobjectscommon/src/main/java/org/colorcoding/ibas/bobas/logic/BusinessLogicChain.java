package org.colorcoding.ibas.bobas.logic;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import org.colorcoding.ibas.bobas.approval.IApprovalData;
import org.colorcoding.ibas.bobas.bo.BOUtilities;
import org.colorcoding.ibas.bobas.bo.BusinessObject;
import org.colorcoding.ibas.bobas.bo.IBOStorageTag;
import org.colorcoding.ibas.bobas.bo.IBusinessObject;
import org.colorcoding.ibas.bobas.bo.IBusinessObjects;
import org.colorcoding.ibas.bobas.common.DateTimes;
import org.colorcoding.ibas.bobas.common.ICriteria;
import org.colorcoding.ibas.bobas.common.Strings;
import org.colorcoding.ibas.bobas.core.IPropertyInfo;
import org.colorcoding.ibas.bobas.data.ArrayList;
import org.colorcoding.ibas.bobas.data.DateTime;
import org.colorcoding.ibas.bobas.exception.BasRuntimeException;
import org.colorcoding.ibas.bobas.i18n.I18N;
import org.colorcoding.ibas.bobas.logic.common.BOLogst;
import org.colorcoding.ibas.bobas.logic.common.BONumbering;
import org.colorcoding.ibas.bobas.logic.common.BOSeriesNumbering;
import org.colorcoding.ibas.bobas.message.Logger;
import org.colorcoding.ibas.bobas.message.MessageLevel;
import org.colorcoding.ibas.bobas.organization.IUser;
import org.colorcoding.ibas.bobas.period.IPeriodData;
import org.colorcoding.ibas.bobas.repository.ITransaction;

/**
 * 业务逻辑链
 */
class BusinessLogicChain implements IBusinessLogicChain {

	public BusinessLogicChain(ITransaction transaction) {
		this.setTransaction(transaction);
		this.setId();
	}

	private String id;

	public final String getId() {
		return id;
	}

	private final void setId() {
		this.id = Strings.format("%s_%s", this.getTransaction().getId(), this.hashCode());
	}

	private BusinessLogicChain parentChain;

	protected BusinessLogicChain getParentChain() {
		return parentChain;
	}

	private void setParentChain(BusinessLogicChain parentChain) {
		this.parentChain = parentChain;
	}

	private Object root;

	protected final Object getRoot() {
		return root;
	}

	private final void setRoot(Object root) {
		this.root = root;
	}

	private IBusinessObject trigger;

	@Override
	@SuppressWarnings("unchecked")
	public final <T extends IBusinessObject> T getTrigger() {
		return (T) this.trigger;
	}

	@Override
	public final <T extends IBusinessObject> void setTrigger(T trigger) {
		this.trigger = trigger;
	}

	private IBusinessObject triggerCopy;

	@SuppressWarnings("unchecked")
	protected final <T extends IBusinessObject> T getTriggerCopy() {
		return (T) this.triggerCopy;
	}

	@Override
	public final <T extends IBusinessObject> void setTriggerCopy(T trigger) throws BusinessLogicException {
		// 副本版本更高，不能被覆盖逻辑
		if (!this.getTrigger().isNew() && this.getTrigger() instanceof IBOStorageTag
				&& trigger instanceof IBOStorageTag) {
			IBOStorageTag hostTag = (IBOStorageTag) this.getTrigger();
			IBOStorageTag copyTag = (IBOStorageTag) trigger;
			if (copyTag.getLogInst() > hostTag.getLogInst()) {
				throw new BusinessLogicException(I18N.prop("msg_bobas_bo_copy_is_newer", this.getTrigger().toString()));
			}
		}
		this.triggerCopy = trigger;

	}

	private ITransaction transaction;

	protected final ITransaction getTransaction() {
		return this.transaction;
	}

	final void setTransaction(ITransaction transaction) {
		Objects.requireNonNull(transaction);
		this.transaction = transaction;
	}

	private IUser user;

	protected final IUser getUser() {
		return user;
	}

	final void setUser(IUser user) {
		this.user = user;
	}

	private ArrayList<Class<?>> skipContractTypes;

	private ArrayList<Class<?>> localSkipContractTypes;

	public final ArrayList<Class<?>> getSkipContractTypes() {
		if (this.skipContractTypes == null) {
			this.skipContractTypes = new ArrayList<>();
		}
		return skipContractTypes;
	}

	void setSkipContractTypes(ArrayList<Class<?>> skipContractTypes) {
		this.skipContractTypes = skipContractTypes;
	}

	@Override
	public void addSkipLogics(Class<?> contractType) {
		this.addSkipLogics(contractType, true);
	}

	@Override
	public void addSkipLogics(Class<?> contractType, boolean recursive) {
		if (recursive) {
			this.getSkipContractTypes().add(contractType);
		} else {
			if (this.localSkipContractTypes == null) {
				this.localSkipContractTypes = new ArrayList<>();
			}
			this.localSkipContractTypes.add(contractType);
		}
	}

	private boolean isSkipped(IBusinessLogicContract contract) {
		return this.getSkipContractTypes().contains(c -> c.isInstance(contract))
				|| (this.localSkipContractTypes != null
						&& this.localSkipContractTypes.contains(c -> c.isInstance(contract)));
	}

	/**
	 * 执行正向逻辑
	 */
	private final void forwardLogics() {
		// 执行正向逻辑
		Logger.log(MessageLevel.INFO, "logics chain [%s]: forward logics, count [%s].", this.hashCode(),
				this.getTriggerLogics().size());
		for (BusinessLogic<?, ?> logic : this.getTriggerLogics()) {
			if (logic == null) {
				continue;
			}
			// 跳过设置的契约逻辑
			if (logic.getContract() != null) {
				if (this.isSkipped(logic.getContract())) {
					Logger.log(MessageLevel.DEBUG, BusinessLogic.MSG_LOGICS_SKIP_LOGIC_EXECUTION,
							logic.getClass().getName(), "Skipped", "true");
					continue;
				}
			}
			logic.forward();
		}
	}

	/**
	 * 执行反向逻辑
	 */
	private final void reverseLogics() {
		// 执行反向逻辑
		Logger.log(MessageLevel.INFO, "logics chain [%s]: reverse logics, count [%s].", this.hashCode(),
				this.getTriggerCopyLogics().size());
		for (BusinessLogic<?, ?> logic : this.getTriggerCopyLogics()) {
			if (logic == null) {
				continue;
			}
			// 跳过设置的契约逻辑
			if (logic.getContract() != null) {
				if (this.isSkipped(logic.getContract())) {
					Logger.log(MessageLevel.DEBUG, BusinessLogic.MSG_LOGICS_SKIP_LOGIC_EXECUTION,
							logic.getClass().getName(), "Skipped", "true");
					continue;
				}
			}
			logic.reverse();
		}
	}

	/**
	 * 执行逻辑
	 */
	@Override
	public final void execute() throws BusinessLogicException {
		// 执行当前逻辑，再执行被影响对象逻辑，最后保存触发对象
		Objects.requireNonNull(this.getTransaction());
		// 执行逻辑，先反向，再正向
		DateTime startTime = DateTimes.now();
		Logger.log(MessageLevel.INFO, "logics chain [%s]: starts at [%s].", this.hashCode(),
				DateTimes.toString(startTime, DateTimes.FORMAT_TIME));
		if (!this.getTrigger().isNew() && this.getTriggerCopy() != null) {
			// 非新建，则先反向逻辑
			this.reverseLogics();
		}
		if (!this.getTrigger().isDeleted()) {
			// 非删除，则执行正向逻辑
			this.forwardLogics();
		}
		// 保存逻辑影响对象
		List<IBusinessLogic<?>> logics = this.getLogics();
		ArrayList<IBusinessObject> beAffecteds = new ArrayList<>(logics.size());
		for (IBusinessLogic<?> logic : logics) {
			if (logic == null) {
				continue;
			}
			if (logic.getBeAffected() == null) {
				// 空对象
				continue;
			}
			if (logic.getBeAffected() == BOUtilities.VALUE_EMPTY) {
				// 代理对象
				continue;
			}
			// 无效状态数据（已删除的对象跳过）
			if (logic.getBeAffected().isNew() && logic.getBeAffected().isDeleted()) {
				continue;
			}
			// 对象集合
			if (logic.getBeAffected() instanceof IBusinessObjectGroup) {
				for (IBusinessObject item : (IBusinessObjectGroup) logic.getBeAffected()) {
					if (item == null) {
						// 空对象
						continue;
					}
					if (item == BOUtilities.VALUE_EMPTY) {
						// 代理对象
						continue;
					}
					if (beAffecteds.contains(item)) {
						// 重复的被影响对象，位置后移
						beAffecteds.remove(item);
					}
					beAffecteds.add(item);
				}
				continue;
			}
			// 重复的被影响对象，位置后移
			if (beAffecteds.contains(logic.getBeAffected())) {
				beAffecteds.remove(logic.getBeAffected());
			}
			beAffecteds.add(logic.getBeAffected());
		}
		try {
			// 保存触发对象
			this.getTransaction().save(new IBusinessObject[] { this.getTrigger() });
			// 执行被影响的对象的逻辑
			ICriteria criteria;
			IBusinessObject[] tmpDatas;
			for (IBusinessObject item : beAffecteds) {
				if (item.isDirty() == false) {
					// 没有被修改，则跳过
					continue;
				}
				try (BusinessLogicChain logicChain = BusinessLogicsManager.create()
						.createChain(this.getTransaction())) {
					logicChain.setParentChain(this);
					logicChain.setUser(this.getUser());
					logicChain.setRoot(this.getTrigger());
					logicChain.setTrigger(item);
					logicChain.setSkipContractTypes(this.getSkipContractTypes());

					if (item.isNew() == false) {
						if (item instanceof BONumbering || item instanceof BOSeriesNumbering
								|| item instanceof BOLogst) {
							// 提高性能，编号不查询副本
							logicChain.setTriggerCopy(null);
						} else if (item.isSavable() == false) {
							// 不保存的对象，则不查询副本
							logicChain.setTriggerCopy(null);
						} else if (item.isDirty() == false) {
							// 主体未被修改，使用主体
							logicChain.setTriggerCopy(item);
						} else {
							// 主体被修改，则查询副本
							criteria = item.getCriteria();
							if (criteria == null || criteria.getConditions().isEmpty()) {
								throw new BusinessLogicException(I18N.prop("msg_bobas_invalid_criteria"));
							}
							criteria.setResultCount(1);
							tmpDatas = this.getTransaction().fetch(item.getClass(), criteria);
							if (tmpDatas == null || tmpDatas.length != 1) {
								throw new BusinessLogicException(I18N.prop("msg_bobas_fetch_bo_copy_failed", item));
							}
							if (BOUtilities.isNewer(tmpDatas[0], item)) {
								throw new BusinessLogicException(
										I18N.prop("msg_bobas_bo_copy_is_newer", item.toString()));
							}
							logicChain.setTriggerCopy(tmpDatas[0]);
						}
					}
					logicChain.execute();
				}
			}
			DateTime endTime = DateTimes.now();
			Logger.log(MessageLevel.INFO, "logics chain [%s]: ends at [%s].", this.hashCode(),
					DateTimes.toString(endTime, DateTimes.FORMAT_TIME));
		} catch (BasRuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new BusinessLogicException(e.getMessage(), e);
		}
	}

	protected Collection<BusinessLogic<?, ?>> analyzeContracts(IBusinessObject data) {
		/**
		 * 分析并创建契约服务
		 */
		Function<IBusinessLogicContract, BusinessLogic<?, ?>> analyzer = new Function<IBusinessLogicContract, BusinessLogic<?, ?>>() {

			@Override
			public BusinessLogic<?, ?> apply(IBusinessLogicContract contract) {
				Class<?> tmpClass = contract.getClass();
				// 开始检查契约
				while (tmpClass != null) {
					for (Class<?> item : tmpClass.getInterfaces()) {
						if (!IBusinessLogicContract.class.isAssignableFrom(tmpClass)) {
							continue;
						}
						// 存在契约，创建契约对应的逻辑实例
						BusinessLogic<?, ?> logic = BusinessLogicsManager.create().createLogic(item);
						if (logic == null) {
							throw new BusinessLogicException(I18N.prop("msg_bobas_not_found_bo_logic", item.getName()));
						}
						logic.setLogicChain(BusinessLogicChain.this);
						logic.setContract(contract);
						return logic;
					}
					// 检查基类的契约
					tmpClass = tmpClass.getSuperclass();
					if (tmpClass != null) {
						if (tmpClass.equals(IBusinessLogicContract.class) || !tmpClass.isInterface()) {
							tmpClass = null;
						}
					}
				}
				return null;
			}
		};
		BusinessLogic<?, ?> logic;
		ArrayList<BusinessLogic<?, ?>> logics = new ArrayList<>(16);
		// 仅业务对象增加默认逻辑
		if (data instanceof IBusinessObject) {
			// 主键编号
			if (data.isSavable() && data.isNew()) {
				logic = analyzer.apply(new BOKeysContract(data));
				logic.setHost(data);
				logics.add(logic);
			}
			// 期间数据
			if (!data.isDeleted() && data.isDirty() && data instanceof IPeriodData) {
				logic = analyzer.apply(new BOPeriodContract((IPeriodData) data));
				logic.setHost(data);
				logics.add(logic);
			}
			// 业务逻辑执行
			logic = analyzer.apply(new BORulesContract(data));
			logic.setHost(data);
			logics.add(logic);
			// 数据标记
			if (data.isSavable() && !data.isDeleted() && data.isDirty() && data instanceof IBOStorageTag) {
				logic = analyzer.apply(new BOStorageTagContract((IBOStorageTag) data));
				logic.setHost(data);
				logics.add(logic);
			}
			// 审批针对直接提交的对象，子链仅保存业务逻辑联动产生的修改。
			if (this.getParentChain() == null && data.isSavable() && data instanceof IApprovalData) {
				if (data == this.getTrigger() && this.getTrigger().isDirty()) {
					logic = analyzer.apply(new BOApprovalContract((IApprovalData) data));
					logic.setHost(data);
					logics.add(logic);
				} else if (data == this.getTriggerCopy() && this.getTrigger().isDirty()) {
					logic = analyzer.apply(new BOApprovalContract((IApprovalData) data));
					logic.setHost(data);
					logics.add(logic);
				}
			}
		}
		// 先子项，再自身（注意：避免嵌套后无限循环寻找契约）
		if (data instanceof BusinessObject) {
			int count;
			Object cData;
			BusinessObject<?> boData = (BusinessObject<?>) data;
			for (IPropertyInfo<?> propertyInfo : boData.properties()) {
				// 跳过值类型
				if (BOUtilities.isValueType(propertyInfo)) {
					continue;
				}
				if (propertyInfo.getValueType() == null) {
					continue;
				}
				if (IBusinessObject.class.isAssignableFrom(propertyInfo.getValueType())) {
					cData = BOUtilities.propertyValue(boData, propertyInfo);
					if (cData instanceof IBusinessObject) {
						count = logics.size();
						logics.addAll(this.analyzeContracts((IBusinessObject) cData));
						for (int i = count - 1; i < logics.size(); i++) {
							logic = logics.get(i);
							if (logic.getParent() == null) {
								logic.setParent(boData);
							}
						}
					}
				} else if (IBusinessObjects.class.isAssignableFrom(propertyInfo.getValueType())) {
					cData = BOUtilities.propertyValue(boData, propertyInfo);
					if (cData instanceof IBusinessObjects) {
						for (IBusinessObject item : ((IBusinessObjects<?, ?>) cData)) {
							count = logics.size();
							logics.addAll(this.analyzeContracts(item));
							for (int i = count - 1; i < logics.size(); i++) {
								logic = logics.get(i);
								if (logic.getParent() == null) {
									logic.setParent(boData);
								}
							}
						}
					}
				}
			}
			cData = null;
			boData = null;
		}
		// 获取自身契约
		if (data instanceof IBusinessLogicsHost) {
			IBusinessLogicContract[] hostContracts = ((IBusinessLogicsHost) data).getContracts();
			if (hostContracts != null) {
				for (IBusinessLogicContract item : hostContracts) {
					logic = analyzer.apply(item);
					if (logic == null) {
						continue;
					}
					logic.setHost(data);
					logics.add(logic);
				}
			}
			hostContracts = null;
		}
		// 仅业务对象增加默认逻辑
		if (data instanceof IBusinessObject) {
			// 数据日志（仅触发对象）
			if (data.isSavable() && data instanceof IBOStorageTag) {
				// “更新”前记录对象日志
				if (data == this.getTriggerCopy() && !this.getTriggerCopy().isDirty()) {
					logic = analyzer.apply(new BOInstanceLogContract((IBOStorageTag) data));
					logic.setHost(data);
					logics.add(logic);
				}
			}
		}
		// 返回并剔除无效的
		return logics.where(c -> c != null);
	}

	private Collection<BusinessLogic<?, ?>> triggerLogics;

	/**
	 * 触发者的业务逻辑
	 * 
	 * @return
	 */
	protected final synchronized Collection<BusinessLogic<?, ?>> getTriggerLogics() {
		if (this.triggerLogics == null) {
			this.triggerLogics = this.analyzeContracts(this.getTrigger());
			Logger.log(MessageLevel.DEBUG, "logics chain [%s]: trigger [%s] has [%s] contracts.", this.hashCode(),
					this.getTrigger(), this.triggerLogics.size());
		}
		return this.triggerLogics;
	}

	private Collection<BusinessLogic<?, ?>> triggerCopyLogics;

	/**
	 * 触发者副本的业务逻辑
	 * 
	 * @return
	 */
	protected final synchronized Collection<BusinessLogic<?, ?>> getTriggerCopyLogics() {
		if (this.triggerCopyLogics == null) {
			this.triggerCopyLogics = this.analyzeContracts(this.getTriggerCopy());
			Logger.log(MessageLevel.DEBUG, "logics chain [%s]: trigger's copy [%s] has [%s] contracts.",
					this.hashCode(), this.getTriggerCopy(), this.triggerCopyLogics.size());
		}
		return this.triggerCopyLogics;
	}

	/**
	 * 全部业务逻辑
	 * 
	 * @return
	 */
	protected final List<IBusinessLogic<?>> getLogics() {
		int aCount = this.triggerLogics != null ? this.triggerLogics.size() : 0;
		int bCount = this.triggerCopyLogics != null ? this.triggerCopyLogics.size() : 0;
		List<IBusinessLogic<?>> logics = new ArrayList<>(aCount + bCount);

		if (this.triggerLogics != null) {
			logics.addAll(this.triggerLogics);
		}
		if (this.triggerCopyLogics != null) {
			logics.addAll(this.triggerCopyLogics);
		}

		return logics;
	}

	@Override
	public void close() throws Exception {
		this.root = null;
		this.user = null;
		this.trigger = null;
		this.triggerCopy = null;
		this.transaction = null;
		if (this.triggerLogics != null) {
			for (BusinessLogic<?, ?> logic : this.triggerLogics) {
				if (logic != null) {
					logic.setLogicChain(null);
					logic.setHost(null);
					logic.setParent(null);
				}
			}
		}
		if (this.triggerCopyLogics != null) {
			for (BusinessLogic<?, ?> logic : this.triggerCopyLogics) {
				if (logic != null) {
					logic.setLogicChain(null);
					logic.setHost(null);
					logic.setParent(null);
				}
			}
		}
		this.triggerLogics = null;
		this.triggerCopyLogics = null;
		this.parentChain = null;
		this.skipContractTypes = null;
		this.localSkipContractTypes = null;
	}

}
