#include <sstream>

int main() {
    std::ostringstream os;
    os << 'A';
    return (os.str() == "A") ? 0 : 1;
}
