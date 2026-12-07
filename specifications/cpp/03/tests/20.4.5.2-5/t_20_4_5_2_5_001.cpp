#include <cassert>
#include <memory>

int main() {
    int* raw = new int(4);
    std::auto_ptr<int> p(raw);
    int* released = p.release();
    assert(released == raw);
    delete released;
    return 0;
}
