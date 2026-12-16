package com.course.selection.ui;

import com.course.selection.db.DBUtil;
import com.course.selection.db.Db;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 通用基础数据表格面板：查询 + 新增 + 编辑 + 删除 + 关键字过滤。
 * 每个实体的 SQL 由 BaseDataPanel 传入，这里不写死表名；
 * 约束校验交给数据库（CHECK / UNIQUE / FOREIGN KEY），失败时把中文提示弹出来。
 */
public class CrudPanel extends JPanel {
    private final String[] columns;
    private final String selectSql;
    private final String insertSql;
    private final String updateSql;
    private final String deleteSql;
    /** 主键是否自增：自增时新增表单不含主键列；学生表学号不自增，新增时需填学号 */
    private final boolean pkAutoIncrement;

    private final DefaultTableModel model;
    private final JTable table;
    private final JTextField searchField = new JTextField(12);
    private final TableRowSorter<DefaultTableModel> sorter;
    private final JLabel footer = new JLabel(" ");

    public CrudPanel(String selectSql, String[] columns,
                     String insertSql, String updateSql, String deleteSql, boolean pkAutoIncrement) {
        this.selectSql = selectSql;
        this.columns = columns;
        this.insertSql = insertSql;
        this.updateSql = updateSql;
        this.deleteSql = deleteSql;
        this.pkAutoIncrement = pkAutoIncrement;

        this.model = UiTheme.readOnlyModel(columns);
        this.table = UiTheme.table(model);
        this.sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);

        setLayout(new BorderLayout(8, 8));
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(10, 10, 6, 10));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        toolbar.add(new JLabel("搜索："));
        toolbar.add(searchField);
        JButton searchBtn = new JButton("查询");
        JButton addBtn = new JButton("新增");
        JButton editBtn = new JButton("编辑");
        JButton delBtn = new JButton("删除");
        JButton refreshBtn = new JButton("刷新");
        searchBtn.addActionListener(this::onSearch);
        searchField.addActionListener(this::onSearch);
        addBtn.addActionListener(e -> openForm(false));
        editBtn.addActionListener(e -> openForm(true));
        delBtn.addActionListener(this::onDelete);
        refreshBtn.addActionListener(e -> refresh());
        toolbar.add(searchBtn);
        toolbar.add(addBtn);
        toolbar.add(editBtn);
        toolbar.add(delBtn);
        toolbar.add(refreshBtn);

        add(toolbar, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 4, 2, 4));
        add(footer, BorderLayout.SOUTH);

        refresh();
    }

    public void refresh() {
        try {
            List<Object[]> rows = Db.query(selectSql);
            UiTheme.fill(model, rows);
            footer.setText("共 " + rows.size() + " 条 · 选中一行后可编辑/删除（约束报错会在这里弹出中文提示）");
        } catch (SQLException e) {
            UiTheme.error(this, DBUtil.friendlyMessage(e));
        }
    }

    private void onSearch(ActionEvent e) {
        String kw = searchField.getText().trim();
        if (kw.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(kw)));
        }
    }

    private void openForm(boolean edit) {
        int viewRow = table.getSelectedRow();
        if (edit && viewRow < 0) {
            UiTheme.info(this, "请先在表格中选中一行");
            return;
        }
        int modelRow = edit ? table.convertRowIndexToModel(viewRow) : -1;

        // 表单字段：编辑时不含主键（第 0 列）；新增时自增主键不含，非自增主键（学号）要填
        int startCol = edit ? 1 : (pkAutoIncrement ? 1 : 0);
        int fieldCount = columns.length - startCol;
        JTextField[] fields = new JTextField[fieldCount];
        JPanel form = new JPanel(new GridLayout(fieldCount, 2, 8, 8));
        for (int i = 0; i < fieldCount; i++) {
            int col = startCol + i;
            fields[i] = new JTextField(16);
            if (edit) {
                Object v = model.getValueAt(modelRow, col);
                fields[i].setText(v == null ? "" : v.toString());
            }
            form.add(new JLabel(columns[col] + "："));
            form.add(fields[i]);
        }

        int result = JOptionPane.showConfirmDialog(this, form, edit ? "编辑记录" : "新增记录",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;

        for (JTextField f : fields) {
            if (f.getText().trim().isEmpty()) {
                UiTheme.info(this, "请把各项填写完整");
                return;
            }
        }

        try {
            if (edit) {
                Object[] params = new Object[fieldCount + 1];
                for (int i = 0; i < fieldCount; i++) params[i] = fields[i].getText().trim();
                params[fieldCount] = model.getValueAt(modelRow, 0);
                Db.update(updateSql, params);
            } else {
                Object[] params = new Object[fieldCount];
                for (int i = 0; i < fieldCount; i++) params[i] = fields[i].getText().trim();
                Db.update(insertSql, params);
            }
            refresh();
            footer.setText("保存成功");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }

    private void onDelete(ActionEvent e) {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            UiTheme.info(this, "请先在表格中选中要删除的一行");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        int confirm = JOptionPane.showConfirmDialog(this, "确定删除选中的记录吗？", "确认删除",
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;
        try {
            Db.update(deleteSql, model.getValueAt(modelRow, 0));
            refresh();
            footer.setText("删除成功");
        } catch (SQLException ex) {
            UiTheme.error(this, DBUtil.friendlyMessage(ex));
        }
    }
}
