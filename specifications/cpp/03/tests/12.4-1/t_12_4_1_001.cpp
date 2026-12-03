#include <cassert>

int count = 0;
class C {
public:
    ~C();
};
C::~C() { ++count; }

int main() {
    { C c; (void)c; }
    assert(count == 1);
    return 0;
}
