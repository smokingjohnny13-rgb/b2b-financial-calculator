package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.data.model.*
import com.example.service.ExportFormat
import com.example.service.accountMetrics
import com.example.ui.i18n.tr
import com.example.ui.viewmodel.BigDealViewModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun Pane(title:String, sub:String="", trailing:String="", onClick:()->Unit) {
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).clickable(onClick=onClick),
        color=MaterialTheme.colorScheme.surface, border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),
        shape=RoundedCornerShape(15.dp)) {
        Row(Modifier.padding(13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
            Column(Modifier.weight(1f)){
                Text(title,fontWeight=FontWeight.Bold,fontSize=16.sp)
                if(sub.isNotEmpty()) Text(sub,fontSize=13.sp,lineHeight=18.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(trailing.isNotEmpty()) Text(trailing,fontSize=13.sp,fontWeight=FontWeight.Bold,modifier=Modifier.widthIn(max=116.dp))
            Icon(Icons.Default.ChevronRight,null,Modifier.size(18.dp))
        }
    }
}

@Composable
private fun DealTile(d:SavedDeal, compare:(()->Unit)?=null, copy:(()->Unit)?=null, click:()->Unit) {
    val figures=SavedFigures(d)
    val account=remember(d) { d.accountMetrics() }
    val main=if(figures?.get(Metric.PRICE)!=null)
        listOf(Metric.PRICE,Metric.MARGIN,Metric.PROFIT)
    else if(d.hasFinancingSnapshot) listOf(Metric.PRINCIPAL,Metric.INTEREST,Metric.COUNT) else emptyList()
    val extra = listOfNotNull(
        account?.ltv?.let {"LTV "+dec(it)}, account?.cac?.let { "CAC "+dec(it) },
        if(d.hasFinancingSnapshot && Metric.PRICE in main) tr("Loan ","Кредит ")+dec(d.financingPrincipal) else null,
        if(d.hasPnlSnapshot) tr("Revenue ","Выручка ")+dec(d.pnlRevenue) else null,
        if(d.hasDealTermsSnapshot) tr("Contract ","Контракт ")+dec(d.dealValue) else null
    )
    val date = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(d.updatedAt))
    OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(17.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick=click).padding(14.dp),
            verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(d.title.ifBlank { tr("Untitled","Без названия") },fontWeight=FontWeight.Bold,fontSize=18.sp)
            Text(listOf(d.clientName,date,d.currencyCode).filter(String::isNotBlank).joinToString(" · "),
                fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(main.isNotEmpty()){
                HorizontalDivider()
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    main.forEach { key->
                        Column(Modifier.weight(1f)) {
                            Text(tr(key.en,key.ru),fontSize=12.sp,lineHeight=16.sp)
                            val value=figures?.get(key)
                            val display=when {
                                key==Metric.COUNT -> value?.toInt()?.toString() ?: "—"
                                key==Metric.PRINCIPAL -> dec(d.financingPrincipal)
                                else -> dec(value)+if(key.pct && value!=null)" %" else ""
                            }
                            Text(display,fontWeight=FontWeight.Bold,fontSize=15.sp)
                        }
                    }
                }
            }
            if(extra.isNotEmpty())Text(extra.joinToString(" · "),fontSize=13.sp)
        }
        if(copy!=null) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth()) {
                if(compare!=null) TextButton(onClick=compare,Modifier.weight(1f)){Text(tr("Compare","Сравнить"))}
                TextButton(onClick=copy,Modifier.weight(1f)){Text(tr("Copy","Копия"))}
            }
        }
    }
}

@Composable
private fun PageTitle(t:String) = Text(t,fontWeight=FontWeight.Bold,fontSize=23.sp,lineHeight=29.sp,modifier=Modifier.padding(vertical=4.dp))

@Composable
private fun Choices(title:String, close:()->Unit, content:@Composable ColumnScope.()->Unit) {
    AlertDialog(onDismissRequest=close,title={Text(title)}, text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp),content=content)
    },confirmButton={TextButton(onClick=close){Text(tr("Cancel","Отмена"))}})
}

@Composable
internal fun DealWorkspace(vm:BigDealViewModel, tools:@Composable ()->Unit) {
    val saved by vm.savedDeals.collectAsState()
    val clients by vm.clientsList.collectAsState()
    val title by vm.dealTitle.collectAsState()
    val client by vm.clientName.collectAsState()
    val id by vm.session.openId.collectAsState()
    val writing by vm.writing.collectAsState()
    val live by vm.liveForm.collectAsState()
    val before by vm.previous.collectAsState()
    val selected by vm.selectedCurrency.collectAsState()
    val changes = remember(live,before) { live.keys.union(before.keys).filter { live[it]!=before[it] } }
    val dirty = changes.isNotEmpty()
    val label = title.ifBlank { tr("New deal","Новая сделка") }
    val tabs=listOf(tr("Deals","Сделки"),tr("Calculations","Расчёты"),tr("Clients","Клиенты"))
    val icons=listOf(Icons.Default.Work,Icons.Default.Calculate,Icons.Default.People)
    val roots=listOf("deals","catalog","clients")
    var stack by rememberSaveable { mutableStateOf(listOf("deals")) }
    var modal by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var move by remember { mutableStateOf<Move?>(null) }
    var profile by remember { mutableStateOf<ClientNegotiationProfile?>(null) }
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    var payment by rememberSaveable { mutableIntStateOf(-1) }
    var compareId by remember { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftClient by rememberSaveable { mutableStateOf("") }
    val holder=rememberSaveableStateHolder()
    val route=stack.last()
    val module=AppModule.entries.firstOrNull { it.name==route }
    val editor=AppModule.entries.firstOrNull { "edit/"+it.name==route }
    val top=route in roots
    val current=roots.indexOf(stack.first())
    val changedStatus=when {
        writing -> tr("Saving…","Сохранение…")
        dirty -> tr("Unsaved","Есть изменения")
        id==null -> tr("Draft","Черновик")
        else -> tr("Saved","Сохранено")
    }
    fun push(where:String){
        if(where=="overview" && stack.contains("overview")){
            vm.refreshForm()
            stack=stack.take(stack.indexOf("overview")+1)
            return
        }

        vm.refreshForm()
        if(route!=where) stack=if(where in stack) stack.take(stack.indexOf(where)+1) else stack+where
    }
    fun back(){
        if(stack.size>1) {
            holder.removeState(stack.size.toString()+route)
            stack=stack.dropLast(1)
            vm.refreshForm()
        } else stack=listOf("deals")
    }
    fun guard(action:()->Unit){
        if(writing)return
        if(vm.form()!=vm.previous.value) {pending=action;modal="guard"} else action()
    }
    fun open(d:SavedDeal){
        guard {
            vm.loadDeal(d)
            holder.removeState("2overview")
            stack=listOf(stack.first(),"overview")
        }
    }
    val copySuffix=tr(" (copy)"," (копия)")
    fun naming(which:String){
        draftName=when(which){"new"->"";"copy"->title+if(title.isBlank()) "" else copySuffix;else->title}
        draftClient=if(which=="new") "" else client
        modal=which
    }
    fun save(){
        if(title.isBlank()){naming("name");return}
        modal=""
        vm.storeWorkspace { val action=pending;pending=null;action?.invoke() }
    }
    fun vault(i:Int){vm.selectVaultSubTab(i);push("tools")}
    fun target(m:AppModule){
        vm.refreshForm()
        push(m.name)
    }
    val close={modal="";pending=null;move=null;Unit}
    BackHandler(enabled=!top||current!=0){back()}
    Box(Modifier.fillMaxSize()) {
    Column(if(preview==null)Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}) {
    if(top)tools()
    else if(editor==null) Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
        IconButton(onClick={back()}){Icon(Icons.AutoMirrored.Filled.ArrowBack,tr("Back","Назад"))}
        Column(Modifier.weight(1f).clickable { if(route!="overview")push("overview") }){
            Text(label, fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(listOf(client,selected,changedStatus).filter(String::isNotBlank).joinToString(" · "),fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        IconButton(onClick={modal="menu"}){Icon(Icons.Default.MoreVert,tr("Actions","Действия"))}
    }
    Column(Modifier.fillMaxSize()){
        Box(Modifier.weight(1f)) {
            holder.SaveableStateProvider(stack.size.toString()+route){
                when {
                    editor!=null -> CompositionLocalProvider(LocalMoveReview provides { from:AppModule,to:AppModule ->
                        vm.moves(from).firstOrNull{it.to==to}?.let { move=it;modal="transfer" }
                    }) { ModulesHubScreen(editor.category,vm,editor,
                        onSelectModule={ if(it==null)back() else target(it) },
                        onJumpToModule={target(it)},onNavigateToVault={vault(0)}) }
                    route=="tools" -> DealVaultScreen(vm,onOpen={open(it)},onSave={save()})
                    else -> LazyColumn(Modifier.fillMaxSize().testTag("workspace_$route"),
                        state=rememberEditorListState(),
                        contentPadding=PaddingValues(16.dp,10.dp,16.dp,24.dp),
                        verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        when(route){
                            "deals" -> {
                                item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                    PageTitle(tabs[0]+" · "+saved.size)
                                    Button(onClick={guard {naming("new")}},Modifier.testTag("new_deal")){Text(tr("+ New","+ Новая"))}
                                }}
                                item { OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,
                                    placeholder={ Text(tr("Deal or client","Сделка или клиент")) },leadingIcon={Icon(Icons.Default.Search,null)},shape=RoundedCornerShape(16.dp)) }
                                if(dirty||id!=null||title.isNotBlank()) item { Pane(label,changedStatus,tr("Continue","Продолжить")){push("overview")} }
                                if(saved.isEmpty())item { Pane(tr("Start a calculation","Начать расчёт"),tr("Name it when saving","Название можно указать при сохранении")){stack=listOf("catalog")} }
                                items(saved.filter { (it.clientName+" "+it.title).contains(search.trim(),true) },key={it.id}) { deal->DealTile(deal,
                                    compare=if(saved.size<2)null else ({compareId=deal.id;modal="compare"}),
                                    copy={guard { vm.loadDeal(deal);stack=listOf("deals","overview");naming("copy") }}
                                ){open(deal)} }
                                if(saved.isNotEmpty())item {TextButton(onClick={vm.requestExport(ExportFormat.REGISTRY)}){Text(tr("Export list · CSV","Экспорт списка · CSV"))}}
                                item {TextButton(onClick={vault(2)}){Text(tr("Archive & settings","Архив и настройки"))}}
                            }
                            "clients" -> {
                                item {PageTitle(tabs[2])}
                                item {Text(tr("Viewing a profile preserves your terms.","Просмотр профиля сохраняет условия текущей сделки."))}
                                items(clients,key={it.id}){p->Pane(p.name,p.industry){profile=p;modal="profile"}}
                                val unlinked=saved.filter { it.clientName.isNotBlank() && it.profileId()==null }
                                if(unlinked.isNotEmpty())item {Text(tr("Deals without a linked profile","Сделки без привязки к профилю"),fontWeight=FontWeight.Bold)}
                                items(unlinked){deal->DealTile(deal,
                                    compare=if(saved.size<2)null else ({compareId=deal.id;modal="compare"}),
                                    copy={guard { vm.loadDeal(deal);stack=listOf("deals","overview");naming("copy") }}
                                ){open(deal)}}
                                item {OutlinedButton(onClick={vault(1)}){Text(tr("Manage profiles and history","Профили и история переговоров"))}}
                            }
                            "catalog","pick" -> {
                                item {PageTitle(tabs[1]+" · "+AppModule.entries.size)}
                                item {Pane(label, listOf(client,selected,changedStatus).filter(String::isNotBlank).joinToString(" · ")){push("overview")}}
                                item {OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
                                    placeholder={Text(tr("Search calculations","Найти расчёт"))},leadingIcon={Icon(Icons.Default.Search,null)},shape=RoundedCornerShape(15.dp))}
                                item {Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                    listOf(tr("Pricing","Цены"),tr("Finance","Финансы"),tr("Analytics","Аналитика")).forEachIndexed { index,name ->
                                        FilterChip(selected=category==index && query.isBlank(),onClick={category=index;query=""},label={Text(name,fontSize=12.sp)},modifier=Modifier.weight(1f))
                                    }
                                }}
                                items(AppModule.entries.filter { if(query.isBlank())it.category.ordinal==category else
                                    listOf(it.titleEn,it.titleRu,it.subtitleRu,it.subtitleEn).any { k-> k.contains(query.trim(),true) } },key={it.name}){m->
                                    Pane(tr(m.titleEn,m.titleRu),tr(m.subtitleEn,m.subtitleRu)){ target(m) }
                                }
                            }
                            "overview" -> {
                                item {Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                                    Text(tr("Deal overview","Обзор сделки"),fontWeight=FontWeight.Bold,fontSize=21.sp)
                                    TextButton(onClick={query="";push("pick")}){Text(tr("+ Add","+ Расчёт"))}
                                }}
                                val modules=AppModule.entries.filter { populated(it,live) }
                                if(modules.isEmpty())item {Pane(tr("Choose a calculation","Выбрать расчёт"),tr("Enter your first values","Введите исходные данные")){query="";push("pick")}}
                                items(modules,key={it.name}){m->
                                    Text(tr(m.titleEn,m.titleRu),fontWeight=FontWeight.Bold,modifier=Modifier.padding(bottom=6.dp))
                                    Summary(vm,m,live,overview=true,quick={preview=it},schedule={payment=it}){
                                        if(m==AppModule.MARGIN_MARKUP || m==AppModule.LOAN_AMORT) target(m) else push("edit/"+m.name)
                                    }
                                    if(m==AppModule.SAAS_LTV_FUNNEL) SaaSInputs(vm)
                                    TextButton(onClick={target(m)}){Text(tr("Details & links","Подробности и связи"))}
                                }
                                if(saved.any { it.id!=id }) item {
                                    Pane(tr("Compare deals","Сравнить сделки")){compareId=null;modal="compare"}
                                }
                                item {Pane(tr("Approval & scoring","Согласование и скоринг"),tr("Terms and risks","Условия и риски")){vault(0)}}
                            }
                            else -> if(module!=null){
                                item {PageTitle(tr(module.titleEn,module.titleRu))}
                                item {Summary(vm,module,live,quick={preview=it},schedule={payment=it}){push("edit/"+module.name)}}
                                if(module==AppModule.MARGIN_MARKUP || module==AppModule.LOAN_AMORT)
                                    item {QuickInputs(vm,module,live){preview=it}}
                                if(module==AppModule.SAAS_LTV_FUNNEL)item {SaaSInputs(vm)}
                                item {Connections(vm,module,live,{move=it;modal="transfer"},{target(it)})}
                                item {Pane(tr("Inputs & details","Исходные данные и детали"),tr(module.subtitleEn,module.subtitleRu)){push("edit/"+module.name)}}
                            }
                        }
                    }
                }
            }
        }
        if(!top && route!="tools") Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            val input=editor!=null||module!=null||route=="pick"
            val reviewHere=(editor==AppModule.MARGIN_MARKUP || editor==AppModule.LOAN_AMORT ||
                module==AppModule.MARGIN_MARKUP || module==AppModule.LOAN_AMORT) &&
                changes.any { it.startsWith("margin.") || it.startsWith("fin.") }
            OutlinedButton(onClick={when {editor!=null||route=="pick"->back();module!=null->push("edit/"+module.name);else->modal="export"}},Modifier.weight(1f)){
                Text(if(editor!=null||route=="pick")tr("Done","Готово") else if(input)tr("Edit","Изменить") else tr("Export","Экспорт"))
            }
            Button(onClick={ if(reviewHere) { vm.refreshForm();modal="review" } else if(editor!=null||module!=null)push("overview") else if(dirty)modal="diff" else save() },
                modifier=Modifier.weight(1.3f).testTag("workspace_action"),enabled=!writing){
                Text(if(reviewHere)tr("Review","Сейчас / Будет") else if(input)tr("To deal","К сделке") else if(dirty)tr("Changes","Изменения") else tr("Save","Сохранить"))
            }
        }
        if(editor==null)NavigationBar(containerColor=MaterialTheme.colorScheme.surface,modifier=Modifier.heightIn(min=60.dp)){
            tabs.forEachIndexed {i,t->NavigationBarItem(selected=current==i,onClick={stack=listOf(roots[i])},
                icon={Icon(icons[i],null)},label={Text(t)},modifier=Modifier.testTag("workspace_tab_$i"))}
        }
    }

    }
    preview?.let { field ->
        BackHandler { preview=null }
        PreviewField(vm,field){preview=null}
    }
    }
    if(payment>=0) PaymentDetails(vm,payment){payment=-1}
    if(modal.isNotEmpty()) Choices(when(modal){
        "compare"->tr("Compare deals","Сравнить сделки")
        "new"->tr("New deal","Новая сделка")
        "name"->tr("Name and client","Название и клиент")
        "copy"->tr("Save as","Сохранить как…")
        "guard"->tr("Keep your edits?","Сохранить правки?")
        "export"->tr("Export","Экспорт")
        "profile"->profile?.name.orEmpty()
        "review"->tr("Review changes","Проверить изменения")
        "diff"->tr("Changes","Что изменилось")
        "transfer"->tr("Review transfer","Перенос данных")
        else->label
    },close){
        when(modal){
            "compare"->{
                val current=compareId==null
                val first=if(current) SavedDeal(id=id.orEmpty(),title=label,currencyCode=selected)
                    else saved.find { it.id==compareId }
                if(first!=null)ComparePanel(saved,first,if(current)live else null,first.currencyCode,first.title)
            }
            "new","name","copy"->{
                if(modal!="new" && dirty) FinancialChanges(changes,before,live)
                OutlinedTextField(draftName,{draftName=it.take(120)},label={Text(tr("Deal name","Название сделки"))},singleLine=true,modifier=Modifier.fillMaxWidth().testTag("deal_name"))
                OutlinedTextField(draftClient,{draftClient=it.take(120)},label={Text(tr("Client","Клиент"))},singleLine=true,modifier=Modifier.fillMaxWidth().testTag("deal_client"))
                Button(enabled=draftName.isNotBlank()&&!writing,onClick={
                    if(modal=="new")vm.newWorkspace()
                    vm.dealTitle.value=draftName.trim()
                    if(vm.clientName.value!=draftClient.trim()){vm.selectedClientId.value=null;vm.session.useClient(draftClient.trim())}
                    vm.refreshForm()
                    if(modal=="new"){stack=listOf("deals","overview");modal=""}
                    else if(modal=="copy"){modal="";vm.storeWorkspace(true)}
                    else save()
                },modifier=Modifier.testTag("confirm_name")){Text(if(modal=="new")tr("Create","Создать") else tr("Save","Сохранить"))}
            }
            "guard"->{
                FinancialChanges(changes,before,live)
                Button(onClick={save()}){Text(tr("Save","Сохранить"))}
                TextButton(onClick={val a=pending;close();vm.originalDeal?.let(vm::loadDeal) ?: vm.newWorkspace();a?.invoke()}){Text(tr("Discard changes","Отменить правки"))}
            }
            "review"->{
                Text(label)
                FinancialChanges(changes,before,live)
                Button(onClick={close();push("overview")}){Text(tr("To deal","К сделке"))}
                TextButton(onClick={modal="diff"}){Text(tr("All changes and save","Все изменения и сохранение"))}
            }
            "diff"->{
                Text(label+" · "+selected)
                FinancialChanges(changes,before,live)
                ChangeRows(vm,changes,before,live)
                Button(onClick={save()},modifier=Modifier.testTag("confirm_save")){Text(tr("Save","Сохранить"))}
                TextButton(onClick={naming("copy")}){Text(tr("Save as…","Сохранить как…"))}
                TextButton(onClick={ val old=vm.originalDeal; if(old!=null)vm.loadDeal(old) else vm.newWorkspace();close() }){Text(tr("Discard edits","Отменить изменения"))}
            }
            "export"->{
                Text("$label · $selected · $changedStatus")
                if(dirty) FinancialChanges(changes,before,live)
                Text(tr("Current model, including edits. Only supported sections with data are exported.",
                    "Текущая модель с правками. В документ попадут заполненные разделы, поддерживаемые экспортом."))
                for(format in listOf(ExportFormat.PDF,ExportFormat.CSV)){
                    Button(onClick={close();vm.requestExport(format)},modifier=Modifier.fillMaxWidth()){Text(format.name)}
                }
                if(dirty)TextButton(onClick={pending={modal="export"};save()}){Text(tr("Save before export","Сохранить перед экспортом"))}
            }
            "profile"->profile?.let { p->
                Text(p.industry+" · "+p.standardCurrency)
                Text(tr("Discount","Скидка")+"  "+vm.dealApprovalDiscountPct.value.ifBlank{"—"}+" → "+p.standardOnInvoiceDiscountPct+"%")
                Text(tr("Bonus","Бонус")+"  "+vm.dealApprovalBonusPct.value.ifBlank{"—"}+" → "+p.standardOffInvoiceBonusPct+"%")
                Text(tr("Days","Дней")+"  "+vm.dealApprovalPaymentDays.value.ifBlank{"—"}+" → "+p.agreedPaymentTermsDays)
                Button(onClick={vm.selectClient(p.id);vm.refreshForm();close();push("overview")}){Text(tr("Apply profile terms","Применить условия"))}
                TextButton(onClick={vm.selectedClientId.value=p.id;vm.session.useClient(p.name);vm.refreshForm();close();push("overview")}){Text(tr("Link name only","Привязать без условий"))}
                saved.filter { it.profileId()==p.id }.forEach {d->DealTile(d){close();open(d)}}
            }
            "transfer"->move?.let { action->
                Text("$label · $selected")
                Text(action.label)
                action.lines.forEach { Text(it) }
                if(action.to==AppModule.MARGIN_MARKUP && action.enabled) {
                    action.proposedCost?.let { cost ->
                        ImpactTable(live.priceFigures(),(live+("margin.cost" to cost)).priceFigures(),
                            tr("Now","Сейчас"),tr("After","Будет"))
                    }
                }
                Button(onClick={action.apply();vm.refreshForm();close();target(action.to)},enabled=action.enabled){Text(tr("Apply","Применить"))}
            }
            else->{
                Pane(tr("Save","Сохранить")){if(dirty)modal="diff" else save()}
                Pane(tr("Save as…","Сохранить как…")){naming("copy")}
                Pane(tr("Name and client","Название и клиент")){naming("name")}
                Pane(tr("Export","Экспорт")){modal="export"}
                Pane(tr("Approval","Согласование")){close();vault(0)}
            }
        }
    }
}

private fun SavedDeal.profileId():String? = if(!moduleInputs.startsWith("v1\n")) null else runCatching {
    java.util.Properties().also { it.load(moduleInputs.substring(3).reader()) }.getProperty("workspace.profile")
}.getOrNull()
