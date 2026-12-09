#include <sstream>

int main() {
    std::ostringstream os;
    os.exceptions(std::ios_base::eofbit);
    return (os.exceptions() == std::ios_base::eofbit) ? 0 : 1;
}
