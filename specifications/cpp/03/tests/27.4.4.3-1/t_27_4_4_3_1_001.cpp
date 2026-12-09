#include <sstream>

int main() {
    std::ostringstream os;
    void* p = os;
    bool ok = (p != 0);
    os.setstate(std::ios_base::failbit);
    void* q = os;
    return (ok && q == 0) ? 0 : 1;
}
