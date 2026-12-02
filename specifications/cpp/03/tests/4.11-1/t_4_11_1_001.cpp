#include <cassert>

struct Widget {
    int field;
};

int main() {
    int Widget::* empty = 0;
    assert(empty == 0);
    return 0;
}
