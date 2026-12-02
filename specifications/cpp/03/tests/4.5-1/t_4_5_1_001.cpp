#include <cassert>

int main() {
    unsigned char c = 200;
    int promoted = c;
    assert(promoted == 200);
    return 0;
}
