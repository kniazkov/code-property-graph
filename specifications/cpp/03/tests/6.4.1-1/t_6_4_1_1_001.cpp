#include <cassert>

int main() {
    int r = 0;
    if (true)
        if (false)
            r = 1;
        else
            r = 2;
    assert(r == 2);
    return 0;
}
