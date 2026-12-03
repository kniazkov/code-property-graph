#include <cassert>

class B {
protected:
    int i;
};
class D : public B {
public:
    void set() { i = 3; }
    int get() const { return i; }
};

int main() {
    D d;
    d.set();
    assert(d.get() == 3);
    return 0;
}
