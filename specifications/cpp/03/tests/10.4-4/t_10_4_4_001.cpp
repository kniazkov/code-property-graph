#include <cassert>

struct Base {
    virtual int f() = 0;
};
struct Mid : Base { };
struct Leaf : Mid {
    int f() { return 7; }
};

int main() {
    Leaf l;
    Base* p = &l;
    assert(p->f() == 7);
    return 0;
}
