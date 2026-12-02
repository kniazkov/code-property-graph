#include <cassert>

struct Base {
    virtual ~Base() {}
};

int main() {
    Base* empty = 0;
    Base* result = dynamic_cast<Base*>(empty);
    assert(result == 0);
    return 0;
}
