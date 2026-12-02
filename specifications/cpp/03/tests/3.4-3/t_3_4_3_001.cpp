#include <cassert>

struct S {
    S* self;
};

int main() {
    S s;
    s.self = &s;
    assert(s.self == &s);
    return 0;
}
