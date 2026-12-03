#include <cassert>

class E {
    class I1;
    class I2;
    class I1 { };
};

class E::I2 { };

int main() {
    E e;
    (void)e;
    return 0;
}
