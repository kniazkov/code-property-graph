#include <cassert>

class X {
protected:
    X() {}
};
class Y : public X {
public:
    Y() {}
};

int main() {
    Y y;
    (void)y;
    return 0;
}
