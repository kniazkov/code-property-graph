#include <cassert>

struct C {
    int c;
    C() : c(0) { c = 5; }
};

int main() {
    const C obj;
    assert(obj.c == 5);
    return 0;
}
