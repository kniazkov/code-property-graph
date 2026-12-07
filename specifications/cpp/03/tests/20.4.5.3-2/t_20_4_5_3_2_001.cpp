#include <cassert>
#include <memory>

void take(std::auto_ptr<int> p) {
    assert(p.get() != 0);
    assert(*p == 5);
}

int main() {
    std::auto_ptr<int> a(new int(5));
    take(a);
    return 0;
}
