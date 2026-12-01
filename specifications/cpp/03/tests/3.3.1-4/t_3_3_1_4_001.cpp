#include <cassert>

struct Widget {
    enum Kind { small = 4 };
    int slots[Widget::small];
};

int main() {
    Widget w;
    assert(sizeof(w.slots) / sizeof(int) == 4);
    return 0;
}
