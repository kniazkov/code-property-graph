#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = std::flush(os);
    return (&r == &os) ? 0 : 1;
}
