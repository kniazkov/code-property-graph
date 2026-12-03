#include <cassert>

class A {
    class B { };
public:
    typedef B BB;
};

int main() {
    A::BB x;
    (void)x;
    return 0;
}
