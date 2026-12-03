#include <cassert>

class M {
    friend int helper();
};
int helper() { return 5; }

int main() {
    assert(helper() == 5);
    return 0;
}
