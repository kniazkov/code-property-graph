#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = std::ends(os);
    return (&r == &os) ? 0 : 1;
}
