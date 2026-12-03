#include <cassert>

struct C {
    C* next;
    int v;
};

int main() {
    C c;
    c.v = 1;
    c.next = 0;
    assert(c.v == 1);
    return 0;
}
