#include <cassert>
#include <cstdlib>

int main() {
    void (*e)(int) = &std::exit;
    assert(e != 0);
    return 0;
}
