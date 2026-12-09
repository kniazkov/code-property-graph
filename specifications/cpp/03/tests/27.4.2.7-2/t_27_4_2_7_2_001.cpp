#include <iostream>
#include <sstream>

static int erased = 0;

static void cb(std::ios_base::event e, std::ios_base&, int) {
    if (e == std::ios_base::erase_event) {
        ++erased;
    }
}

int main() {
    {
        std::ostringstream os;
        os.register_callback(cb, 0);
    }
    return (erased >= 1) ? 0 : 1;
}
