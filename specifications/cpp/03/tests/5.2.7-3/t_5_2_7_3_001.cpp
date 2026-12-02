#include <cassert>

struct Base {
    virtual ~Base() {}
};

int main() {
    Base object;
    Base* pointer = &object;
    Base* same = dynamic_cast<Base*>(pointer);
    assert(same == pointer);
    return 0;
}
