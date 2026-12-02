#include <cassert>

class Widget {
public:
    int size() const { return 1; }
    static int count;
};

int Widget::count = 0;

int main() {
    Widget w;
    assert(w.size() == 1);
    assert(Widget::count == 0);
    return 0;
}
