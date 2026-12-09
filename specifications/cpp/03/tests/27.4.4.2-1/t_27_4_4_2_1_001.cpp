#include <sstream>

int main() {
    std::ostringstream os;
    return (os.tie() == 0) ? 0 : 1;
}
