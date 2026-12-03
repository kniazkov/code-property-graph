#include <cassert>

class B {
public:
    virtual int f() { return 1; }
};
class D : public B {
private:
    int f() { return 2; }
};

int main() {
    D d;
    B* pb = &d;
    assert(pb->f() == 2);
    return 0;
}
