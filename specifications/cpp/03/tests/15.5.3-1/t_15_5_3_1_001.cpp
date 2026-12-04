#include <cassert>
#include <exception>

struct G {
    ~G() { assert(std::uncaught_exception()); }
};

void f() { G g; throw 1; }

int main() {
    try { f(); } catch (int) { }
    return 0;
}
