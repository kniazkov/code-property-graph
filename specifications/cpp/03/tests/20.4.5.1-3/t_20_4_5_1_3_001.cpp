#include <cassert>
#include <memory>

int main() {
    std::auto_ptr<int> a(new int(7));
    std::auto_ptr<int> b(a);
    assert(b.get() != 0);
    assert(*b == 7);
    return 0;
}
