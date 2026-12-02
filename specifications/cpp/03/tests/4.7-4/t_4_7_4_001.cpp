#include <cassert>

int main() {
    bool yes = true;
    bool no = false;
    int one = yes;
    int zero = no;
    assert(one == 1);
    assert(zero == 0);
    return 0;
}
