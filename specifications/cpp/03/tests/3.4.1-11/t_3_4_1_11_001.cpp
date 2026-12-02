#include <cassert>

struct Widget {
    int stored;
    Widget(int stored) : stored(stored) {}
};

int main() {
    Widget w(5);
    assert(w.stored == 5);
    return 0;
}
