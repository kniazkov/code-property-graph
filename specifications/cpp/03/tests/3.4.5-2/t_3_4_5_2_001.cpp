#include <cassert>

struct C {
    int member;
};

int main() {
    C c;
    c.member = 5;
    assert(c.member == 5);
    return 0;
}
