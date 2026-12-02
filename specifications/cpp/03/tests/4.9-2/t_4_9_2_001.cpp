#include <cassert>

int main() {
    int whole = 42;
    double exact = whole;
    assert(exact == 42.0);
    bool flag = true;
    double one = flag;
    assert(one == 1.0);
    return 0;
}
