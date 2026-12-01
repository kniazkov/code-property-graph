#include <cassert>

int main() {
    int a = 0;
    int b = 0;

    bool less = &a < &b;
    bool greater = &a > &b;
    bool less_equal = &a <= &b;
    bool greater_equal = &a >= &b;

    assert(less == true || less == false);
    assert(greater == true || greater == false);
    assert(less_equal == true || less_equal == false);
    assert(greater_equal == true || greater_equal == false);

    return 0;
}
