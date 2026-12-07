#include <cassert>
#include <functional>

int main() {
    std::binder1st<std::less<int> > b(std::less<int>(), 5);
    assert(b(10));
    assert(!b(3));
    return 0;
}
