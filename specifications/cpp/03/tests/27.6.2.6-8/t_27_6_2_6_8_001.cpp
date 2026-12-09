#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream& r = os.flush();
    return (&r == &os) ? 0 : 1;
}
