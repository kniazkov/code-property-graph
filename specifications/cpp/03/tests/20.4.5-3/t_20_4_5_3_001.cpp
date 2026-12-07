#include <cassert>
#include <memory>

int main() {
    std::auto_ptr<int> a(new int(5));
    std::auto_ptr<int> b(a);
    assert(a.get() == 0);
    assert(*b == 5);
    return 0;
}
