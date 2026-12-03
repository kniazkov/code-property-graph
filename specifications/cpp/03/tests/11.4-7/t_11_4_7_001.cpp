#include <cassert>

class X {
    int secret;
    friend class Y;
public:
    X() : secret(3) {}
};
class Y {
public:
    int read(X* p) { return p->secret; }
};

int main() {
    X x;
    Y y;
    assert(y.read(&x) == 3);
    return 0;
}
