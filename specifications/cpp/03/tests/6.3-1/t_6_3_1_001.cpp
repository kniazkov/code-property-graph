#include <cassert>

int main() {
    int x = 1;
    {
        int x = 2;
        assert(x == 2);
    }
    assert(x == 1);
    return 0;
}
