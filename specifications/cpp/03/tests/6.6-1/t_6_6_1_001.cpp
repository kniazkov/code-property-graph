#include <cassert>

int main() {
    int x = 0;
    goto done;
    x = 1;
done:
    assert(x == 0);
    return 0;
}
