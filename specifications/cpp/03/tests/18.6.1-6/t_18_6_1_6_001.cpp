#include <cassert>
#include <exception>

int main() {
    {
        std::exception e;
        (void)e;
    }
    assert(true);
    return 0;
}
