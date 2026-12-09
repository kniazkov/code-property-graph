#include <sstream>

static std::ostream& f(std::ostream& os) {
    os.put('x');
    return os;
}

int main() {
    std::ostringstream os;
    os << f;
    return (os.str() == "x") ? 0 : 1;
}
