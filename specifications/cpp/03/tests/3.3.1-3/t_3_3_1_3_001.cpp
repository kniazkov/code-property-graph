#include <cassert>

int main() {
    const int x = 12;
    {
        enum { x = x };
        assert(x == 12);
    }
    return 0;
}
